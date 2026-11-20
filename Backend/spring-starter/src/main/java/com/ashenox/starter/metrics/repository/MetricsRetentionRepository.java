package com.ashenox.starter.metrics.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static com.ashenox.starter.metrics.repository.MetricsRepository.utc;

@Repository
public class MetricsRetentionRepository {
    private static final int BATCH_SIZE = 500;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate batch;

    public MetricsRetentionRepository(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.batch = new TransactionTemplate(transactions);
        batch.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        batch.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public enum Aggregate {
        SEARCH("metric_search_daily", "business_date", "normalized_term"),
        PRODUCT("metric_product_daily", "business_date", "product_id"),
        CATEGORY("metric_category_daily", "business_date", "node_type", "node_id",
                "category_id", "parent_subcategory_id", "level"),
        SESSION("metric_session_hourly", "business_date", "`hour`");

        private final String table;
        private final String[] key;

        Aggregate(String table, String... key) {
            this.table = table;
            this.key = key;
        }
    }

    public int purgeAggregateBatch(Aggregate aggregate, LocalDate cutoff) {
        return batch.execute(status -> deleteLocked(aggregate.table, aggregate.key,
                "business_date<?", "business_date", cutoff));
    }

    public int purgeQuotaBatch(Instant now) {
        return batch.execute(status -> deleteLocked("metric_rate_window",
                new String[]{"session_ref", "minute_start", "bucket"}, "expires_at<?", "expires_at", utc(now)));
    }

    public int purgePendingBatch(Instant now) {
        return batch.execute(status -> {
            // Lock just the session row in the join, before deleting its bootstrap.
            var refs = jdbc.queryForList("""
                    SELECT s.session_ref FROM metric_bootstrap b JOIN metric_session s ON s.session_ref=b.session_ref
                    WHERE b.expires_at<? AND s.state='PENDING'
                    ORDER BY b.expires_at,b.bootstrap_id LIMIT 1 FOR UPDATE OF s SKIP LOCKED
                    """, String.class, utc(now));
            if (refs.isEmpty()) {
                return 0;
            }
            String ref = refs.getFirst();
            jdbc.update("DELETE FROM metric_bootstrap WHERE session_ref=? AND expires_at<?", ref, utc(now));
            return jdbc.update("""
                    DELETE FROM metric_session WHERE session_ref=? AND state='PENDING'
                    AND NOT EXISTS (SELECT 1 FROM metric_bootstrap WHERE session_ref=?)
                    """, ref, ref);
        });
    }

    public int purgeExpiredSessionBatch(Instant now) {
        var cutoff = utc(now);
        return batch.execute(status -> {
            var refs = jdbc.queryForList("""
                    SELECT s.session_ref FROM metric_session s WHERE s.state='ACTIVE' AND s.purge_after<?
                      AND NOT EXISTS (SELECT 1 FROM metric_event_receipt r
                        WHERE r.session_ref=s.session_ref AND r.purge_after>=?)
                    ORDER BY s.purge_after,s.session_ref LIMIT 1 FOR UPDATE SKIP LOCKED
                    """, String.class, cutoff, cutoff);
            if (refs.isEmpty()) {
                return 0;
            }
            String ref = refs.getFirst();
            // Recheck with the session locked. Every writer of views and receipts
            // also holds that lock, including extensions of the receipt deadline.
            Boolean expired = jdbc.queryForObject("""
                    SELECT purge_after<? AND NOT EXISTS (SELECT 1 FROM metric_event_receipt r
                      WHERE r.session_ref=s.session_ref AND r.purge_after>=?)
                    FROM metric_session s WHERE s.session_ref=?
                    """, Boolean.class, cutoff, cutoff, ref);
            if (!Boolean.TRUE.equals(expired)) {
                return 0;
            }

            int receipts = deleteSessionRows("metric_event_receipt", ref);
            int views = deleteSessionRows("metric_entity_seen", ref);
            int quotas = deleteSessionRows("metric_rate_window", ref);
            if (receipts == BATCH_SIZE || views == BATCH_SIZE || quotas == BATCH_SIZE) {
                return receipts + views + quotas;
            }
            return receipts + views + quotas + jdbc.update("DELETE FROM metric_session WHERE session_ref=?", ref);
        });
    }

    private int deleteSessionRows(String table, String ref) {
        return jdbc.update("DELETE FROM " + table + " WHERE session_ref=? LIMIT " + BATCH_SIZE, ref);
    }

    public int clearPredecessorBatch() {
        return batch.execute(status -> {
            var refs = jdbc.queryForList("""
                    SELECT s.session_ref FROM metric_session s WHERE s.predecessor IS NOT NULL
                      AND NOT EXISTS (SELECT 1 FROM metric_session p WHERE p.session_ref=s.predecessor)
                    ORDER BY s.predecessor,s.session_ref LIMIT ? FOR UPDATE SKIP LOCKED
                    """, String.class, BATCH_SIZE);
            jdbc.batchUpdate("UPDATE metric_session SET predecessor=NULL WHERE session_ref=?",
                    refs.stream().map(ref -> new Object[]{ref}).toList());
            return refs.size();
        });
    }

    public int purgeDimensionBatch() {
        return batch.execute(status -> deleteLocked("metric_catalog_dimension", new String[]{"entity_type", "entity_id"},
                """
                item.deleted=TRUE
                AND NOT EXISTS (SELECT 1 FROM metric_entity_seen v
                  WHERE v.entity_type=item.entity_type AND v.entity_id=item.entity_id)
                AND NOT EXISTS (SELECT 1 FROM metric_entity_seen v
                  WHERE item.entity_type='CATEGORY' AND v.category_id=item.entity_id)
                AND NOT EXISTS (SELECT 1 FROM metric_entity_seen v
                  WHERE item.entity_type='SUBCATEGORY' AND v.parent_subcategory_id=item.entity_id)
                AND NOT EXISTS (SELECT 1 FROM metric_product_daily p
                  WHERE item.entity_type='PRODUCT' AND p.product_id=item.entity_id)
                AND NOT EXISTS (SELECT 1 FROM metric_category_daily c
                  WHERE c.node_type=item.entity_type AND c.node_id=item.entity_id)
                AND NOT EXISTS (SELECT 1 FROM metric_category_daily c
                  WHERE item.entity_type='CATEGORY' AND c.category_id=item.entity_id)
                AND NOT EXISTS (SELECT 1 FROM metric_category_daily c
                  WHERE item.entity_type='SUBCATEGORY' AND c.parent_subcategory_id=item.entity_id)
                """, "entity_type,entity_id"));
    }

    // Table, key and predicate are supplied only by fixed repository statements.
    private int deleteLocked(String table, String[] key, String predicate, String orderBy, Object... arguments) {
        Object[] parameters = Arrays.copyOf(arguments, arguments.length + 1);
        parameters[arguments.length] = BATCH_SIZE;
        String selection = "SELECT " + String.join(",", key) + " FROM " + table
                + " item WHERE " + predicate + " ORDER BY " + orderBy + " LIMIT ? FOR UPDATE SKIP LOCKED";
        List<Object[]> rows = jdbc.query(selection, (rs, row) -> {
            Object[] values = new Object[key.length];
            for (int i = 0; i < values.length; i++) {
                values[i] = rs.getObject(i + 1);
            }
            return values;
        }, parameters);

        if (!rows.isEmpty()) {
            String[] conditions = Arrays.stream(key).map(column -> column + "=?").toArray(String[]::new);
            jdbc.batchUpdate("DELETE FROM " + table + " WHERE " + String.join(" AND ", conditions), rows);
        }
        return rows.size();
    }
}
