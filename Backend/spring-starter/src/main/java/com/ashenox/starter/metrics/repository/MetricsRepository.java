package com.ashenox.starter.metrics.repository;

import com.ashenox.starter.metrics.config.MetricsDatabase;
import com.ashenox.starter.metrics.service.MetricsException;
import com.ashenox.starter.metrics.service.MetricsValues;
import com.ashenox.starter.shared.error.ApiErrorCode;
import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.JdbcTemplate;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

@Repository
public class MetricsRepository {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(MetricsRepository.class);
    private final java.util.concurrent.atomic.LongAdder duplicates = new java.util.concurrent.atomic.LongAdder();
    private final java.util.concurrent.atomic.LongAdder rejected = new java.util.concurrent.atomic.LongAdder();
    private final java.util.concurrent.atomic.LongAdder failures = new java.util.concurrent.atomic.LongAdder();
    private final MetricsDatabase database;
    public MetricsRepository(MetricsDatabase database) { this.database = database; }
    public JdbcTemplate sql() { return database.jdbc(); }
    public <T> T write(Supplier<T> action) {
        try { return database.transaction().execute(status -> action.get()); }
        catch (MetricsException e) {
            rejected.increment(); LOG.debug("event=metrics_rejected code={} total={}", e.code, rejected.sum()); throw e;
        } catch (RuntimeException e) {
            failures.increment(); LOG.debug("event=metrics_write_failed total={}", failures.sum()); throw e;
        }
    }
    /** Process-local operational counters; never expose visitor identifiers or query text. */
    public java.util.Map<String, Long> operationalCounts() {
        return java.util.Map.of("duplicates", duplicates.sum(), "rejected", rejected.sum(), "failures", failures.sum());
    }
    public static LocalDateTime utc(Instant value) { return LocalDateTime.ofInstant(value, ZoneOffset.UTC); }
    public static Instant instant(ResultSet rs, String field) throws SQLException {
        LocalDateTime value = rs.getObject(field, LocalDateTime.class);
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
    public boolean enabled() { return Boolean.TRUE.equals(sql().queryForObject("SELECT enabled FROM metric_capture_state WHERE id=1", Boolean.class)); }
    public record Session(String ref, String hash, String state, Instant started, Instant last, String predecessor) { }
    private Session session(ResultSet rs, int row) throws SQLException {
        return new Session(rs.getString("session_ref"),rs.getString("cookie_hash"),rs.getString("state"),
                instant(rs,"started_at"),instant(rs,"last_activity_at"),rs.getString("predecessor"));
    }
    public Session byHash(String hash) {
        return sql().query("SELECT * FROM metric_session WHERE cookie_hash=?",this::session,hash).stream().findFirst().orElse(null);
    }
    public Session byRef(String ref, boolean lock) {
        return sql().query("SELECT * FROM metric_session WHERE session_ref=?" + (lock ? " FOR UPDATE" : ""),this::session,ref).stream().findFirst().orElse(null);
    }
    public Session authorized(String cookie, String ref, Instant occurred, Instant now) {
        MetricsValues.uuid(ref);
        if (cookie == null || cookie.length() > 128) throw new MetricsException(409,ApiErrorCode.METRICS_COOKIE_UNAVAILABLE);
        Session current = byHash(MetricsValues.hash(cookie));
        if (current == null) throw MetricsException.expired();
        boolean old = !current.ref().equals(ref);
        if (old) {
            if (!ref.equals(current.predecessor()) || !occurred.isBefore(current.started())) throw MetricsException.expired();
        }
        Session target = byRef(ref,true);
        if (target == null || !"ACTIVE".equals(target.state()) || now.isAfter(target.last().plusSeconds(2400))
                || occurred.isBefore(target.started()) || !occurred.isBefore(target.last().plusSeconds(1800))) throw MetricsException.expired();
        return target;
    }
    public void quota(String ref, String bucket, int limit, Instant now) {
        Instant minute = now.truncatedTo(ChronoUnit.MINUTES);
        sql().update("INSERT INTO metric_rate_window(session_ref,minute_start,bucket,quantity,expires_at) VALUES(?,?,?,0,?) ON DUPLICATE KEY UPDATE quantity=quantity",ref,utc(minute),bucket,utc(minute.plusSeconds(120)));
        Long count = sql().queryForObject("SELECT quantity FROM metric_rate_window WHERE session_ref=? AND minute_start=? AND bucket=?",Long.class,ref,utc(minute),bucket);
        if (count >= limit) throw new MetricsException(429,ApiErrorCode.METRICS_RATE_LIMITED,60-now.getEpochSecond()%60);
        sql().update("UPDATE metric_rate_window SET quantity=quantity+1 WHERE session_ref=? AND minute_start=? AND bucket=?",ref,utc(minute),bucket);
    }
    public boolean duplicate(String ref,String id,String fingerprint) {
        List<String> hashes = sql().queryForList("SELECT payload_hash FROM metric_event_receipt WHERE session_ref=? AND event_id=?",String.class,ref,id);
        if (hashes.isEmpty()) return false;
        if (!hashes.getFirst().equals(fingerprint)) throw new MetricsException(409,ApiErrorCode.METRICS_IDENTITY_CONFLICT);
        duplicates.increment(); LOG.debug("event=metrics_duplicate total={}", duplicates.sum());
        return true;
    }
    public void receipt(Session s,String id,String type,String fingerprint,Instant now) {
        Instant purge = s.last().plusSeconds(2400);
        if (purge.isBefore(now.plusSeconds(600))) purge=now.plusSeconds(600);
        sql().update("INSERT INTO metric_event_receipt VALUES(?,?,?,?,?,?)",s.ref(),id,type,fingerprint,utc(now),utc(purge));
    }
    public void advance(Session s,Instant activity) {
        if (!activity.isAfter(s.last())) return;
        sql().update("UPDATE metric_session SET last_activity_at=?,purge_after=? WHERE session_ref=?",utc(activity),utc(activity.plusSeconds(2400)),s.ref());
        sql().update("UPDATE metric_event_receipt SET purge_after=GREATEST(purge_after,?) WHERE session_ref=?",utc(activity.plusSeconds(2400)),s.ref());
    }
    public record Node(String type,long id,String name,long category,long parent,int level) { }
    public Node product(long id) {
        return sql().query("""
                SELECT p.id,p.nombre FROM products p WHERE p.id=? AND p.activo=TRUE
                AND EXISTS (SELECT 1 FROM product_variants v WHERE v.product_id=p.id AND v.activo=TRUE)
                FOR SHARE
                """,(rs,n)->new Node("PRODUCT",rs.getLong(1),rs.getString(2),0,0,0),id)
                .stream().findFirst().orElseThrow(MetricsException::invalid);
    }
    public List<Node> category(Long category, Long subcategory) {
        List<Node> path = new ArrayList<>();
        if (subcategory != null) {
            Node leaf = subcategory(subcategory, false);
            if (category != null && category != leaf.category()) throw MetricsException.invalid();
            category = leaf.category();
            path.add(leaf);
            if (leaf.parent() != 0) {
                Node parent = subcategory(leaf.parent(), false);
                if (parent.level() != 1 || parent.category() != category) throw MetricsException.invalid();
                path.add(parent);
            }
        }
        if (category == null) throw MetricsException.invalid();

        // Match the catalog's root-first order. Refresh the names and recheck the
        // path after taking the locks so a stale read cannot write a dimension.
        List<Node> nodes = new ArrayList<>();
        nodes.add(sql().query("SELECT id,nombre FROM categories WHERE id=? AND activo=TRUE FOR SHARE",
                (rs, row) -> new Node("CATEGORY", rs.getLong(1), rs.getString(2), rs.getLong(1), 0, 0), category)
                .stream().findFirst().orElseThrow(MetricsException::invalid));
        path.sort(Comparator.comparingLong(Node::id));
        for (Node expected : path) {
            Node locked = subcategory(expected.id(), true);
            if (locked.category() != expected.category() || locked.parent() != expected.parent()) {
                throw MetricsException.invalid();
            }
            nodes.add(locked);
        }
        return nodes;
    }

    private Node subcategory(long id, boolean lock) {
        return sql().query("""
                SELECT id,nombre,category_id,parent_subcategory_id FROM subcategories WHERE id=?
                """ + (lock ? " FOR SHARE" : ""),
                (rs, row) -> new Node("SUBCATEGORY", rs.getLong(1), rs.getString(2), rs.getLong(3),
                        rs.getLong(4), rs.getObject(4) == null ? 1 : 2), id)
                .stream().findFirst().orElseThrow(MetricsException::invalid);
    }
    public void visit(Session session,Node node,Instant occurred) {
        var date=occurred.atZone(MetricsValues.ZONE).toLocalDate();
        Integer seen=sql().queryForObject("SELECT COUNT(*) FROM metric_entity_seen WHERE session_ref=? AND entity_type=? AND entity_id=?",Integer.class,session.ref(),node.type(),node.id());
        if (seen != 0) return;
        sql().update("INSERT INTO metric_entity_seen VALUES(?,?,?,?,?,?,?)",session.ref(),node.type(),node.id(),date,node.category(),node.parent(),node.level());
        sql().update("INSERT INTO metric_catalog_dimension(entity_type,entity_id,name,deleted) VALUES(?,?,?,FALSE) ON DUPLICATE KEY UPDATE name=VALUES(name)",node.type(),node.id(),node.name());
        if (node.type().equals("PRODUCT")) sql().update("INSERT INTO metric_product_daily VALUES(?,?,1) ON DUPLICATE KEY UPDATE session_count=session_count+1",date,node.id());
        else sql().update("INSERT INTO metric_category_daily VALUES(?,?,?,?,?,?,1) ON DUPLICATE KEY UPDATE session_count=session_count+1",date,node.type(),node.id(),node.category(),node.parent(),node.level());
    }
}
