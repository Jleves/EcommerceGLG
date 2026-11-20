package com.ashenox.starter.metrics.repository;

import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Entity;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Range;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Subcategory;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Term;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Totals;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class MetricsReportQueries {
    private static final int TOP = 20;
    private final JdbcTemplate jdbc;

    public MetricsReportQueries(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Summary(Totals totals, Map<Integer, Long> hours, Map<Integer, Long> weekdays,
                          List<Term> searches, List<Term> emptySearches, List<Entity> products,
                          List<Entity> categories, List<Subcategory> subcategories) {
        public static Summary empty() {
            return new Summary(new Totals(0, 0, 0), Map.of(), Map.of(), List.of(), List.of(),
                    List.of(), List.of(), List.of());
        }
    }

    public Instant captureStartedAt() {
        return jdbc.queryForObject("SELECT first_capture_at FROM metric_capture_state WHERE id=1",
                (rs, row) -> MetricsRepository.instant(rs, "first_capture_at"));
    }

    public boolean hasCategoryPath(Range range, long category, Long subcategory) {
        var start = range.from();
        var end = range.to().plusDays(1);
        if (subcategory == null) {
            return Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM metric_category_daily
                      WHERE category_id=? AND business_date>=? AND business_date<?)
                    """, Boolean.class, category, start, end));
        }
        // A level 2 visit also proves its historical parent path. The parent itself may
        // have been counted on another day or path earlier in the same session.
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM metric_category_daily
                  WHERE category_id=? AND business_date>=? AND business_date<? AND
                    ((level=1 AND node_id=?) OR (level=2 AND parent_subcategory_id=?)))
                """, Boolean.class, category, start, end, subcategory, subcategory));
    }

    public Summary querySummary(Range range, Long category, Long subcategory) {
        var start = range.from();
        var end = range.to().plusDays(1);
        var hours = distribution("`hour`", range);
        long sessions = hours.values().stream().mapToLong(Long::longValue).sum();
        var totals = jdbc.queryForObject("""
                SELECT COALESCE(SUM(search_count),0), COALESCE(SUM(empty_count),0)
                FROM metric_search_daily WHERE business_date>=? AND business_date<?
                """, (rs, row) -> new Totals(sessions, rs.getLong(1), rs.getLong(2)), start, end);
        return new Summary(totals, hours, distribution("WEEKDAY(business_date)+1", range),
                terms(range, false), terms(range, true), products(range), categories(range, category),
                category == null ? List.of() : subcategories(range, category, subcategory));
    }

    private Map<Integer, Long> distribution(String bucket, Range range) {
        return jdbc.query("""
                SELECT %s AS bucket, SUM(session_count) FROM metric_session_hourly
                WHERE business_date>=? AND business_date<? GROUP BY bucket
                """.formatted(bucket), rs -> {
            Map<Integer, Long> counts = new HashMap<>();
            while (rs.next()) {
                counts.put(rs.getInt(1), rs.getLong(2));
            }
            return counts;
        }, range.from(), range.to().plusDays(1));
    }

    private List<Term> terms(Range range, boolean empty) {
        String counter = empty ? "empty_count" : "search_count";
        return jdbc.query("""
                SELECT normalized_term, SUM(%s) AS total FROM metric_search_daily
                WHERE business_date>=? AND business_date<? GROUP BY normalized_term HAVING total>0
                ORDER BY total DESC, normalized_term ASC LIMIT ?
                """.formatted(counter), (rs, row) -> new Term(rs.getString(1), rs.getLong(2)),
                range.from(), range.to().plusDays(1), TOP);
    }

    private List<Entity> products(Range range) {
        return jdbc.query("""
                SELECT ranked.id,d.name,d.deleted,ranked.total FROM (
                  SELECT product_id AS id, SUM(session_count) AS total FROM metric_product_daily
                  WHERE business_date>=? AND business_date<?
                  GROUP BY product_id ORDER BY total DESC, product_id ASC LIMIT ?
                ) ranked JOIN metric_catalog_dimension d ON d.entity_type='PRODUCT' AND d.entity_id=ranked.id
                ORDER BY ranked.total DESC, ranked.id ASC
                """, (rs, row) -> new Entity(rs.getLong(1), rs.getString(2), rs.getBoolean(3), rs.getLong(4)),
                range.from(), range.to().plusDays(1), TOP);
    }

    private List<Entity> categories(Range range, Long category) {
        String selectedCategory = category == null ? "" : "AND category_id=?";
        String sql = """
                SELECT ranked.id,d.name,d.deleted,ranked.total FROM (
                  SELECT node_id AS id, SUM(session_count) AS total FROM metric_category_daily
                  WHERE business_date>=? AND business_date<? AND level=0 %s
                  GROUP BY node_id ORDER BY total DESC, node_id ASC LIMIT ?
                ) ranked JOIN metric_catalog_dimension d ON d.entity_type='CATEGORY' AND d.entity_id=ranked.id
                ORDER BY ranked.total DESC, ranked.id ASC
                """.formatted(selectedCategory);
        Object[] parameters = category == null
                ? new Object[]{range.from(), range.to().plusDays(1), TOP}
                : new Object[]{range.from(), range.to().plusDays(1), category, TOP};
        return jdbc.query(sql, (rs, row) -> new Entity(rs.getLong(1), rs.getString(2), rs.getBoolean(3), rs.getLong(4)),
                parameters);
    }

    private List<Subcategory> subcategories(Range range, long category, Long subcategory) {
        long storedParent = subcategory == null ? 0L : subcategory;
        long parentId = subcategory == null ? category : subcategory;
        int level = subcategory == null ? 1 : 2;
        return jdbc.query("""
                SELECT ranked.id,d.name,d.deleted,ranked.total FROM (
                  SELECT node_id AS id, SUM(session_count) AS total FROM metric_category_daily
                  WHERE category_id=? AND parent_subcategory_id=? AND business_date>=? AND business_date<? AND level=?
                  GROUP BY node_id ORDER BY total DESC, node_id ASC LIMIT ?
                ) ranked JOIN metric_catalog_dimension d ON d.entity_type='SUBCATEGORY' AND d.entity_id=ranked.id
                ORDER BY ranked.total DESC, ranked.id ASC
                """, (rs, row) -> new Subcategory(rs.getLong(1), parentId, level, rs.getString(2),
                        rs.getBoolean(3), rs.getLong(4)), category, storedParent, range.from(), range.to().plusDays(1),
                level, TOP);
    }
}
