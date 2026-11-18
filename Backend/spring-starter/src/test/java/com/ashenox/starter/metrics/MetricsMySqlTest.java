package com.ashenox.starter.metrics;

import com.ashenox.starter.metrics.config.*;
import com.ashenox.starter.metrics.dto.MetricsEventRequest;
import com.ashenox.starter.metrics.repository.MetricsRepository;
import com.ashenox.starter.metrics.service.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
class MetricsMySqlTest {
    @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4").withCommand("--log-bin-trust-function-creators=1");
    static final Instant NOW=Instant.parse("2026-11-18T02:59:00Z");
    MetricsDatabase database;
    MetricsRepository repository;
    MetricsSessionService sessions;
    MetricsIngestionService ingestion;
    MetricsSearchService searches;
    MetricsProperties properties;
    @BeforeAll static void migrate() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).load().migrate();
    }
    @BeforeEach void setup() {
        database=new MetricsDatabase(new MockEnvironment().withProperty("spring.datasource.url",MYSQL.getJdbcUrl())
                .withProperty("spring.datasource.username",MYSQL.getUsername()).withProperty("spring.datasource.password",MYSQL.getPassword()));
        repository=new MetricsRepository(database);
        for(String table:List.of("metric_event_receipt","metric_entity_seen","metric_bootstrap","metric_session","metric_rate_window","metric_search_daily","metric_product_daily","metric_category_daily","metric_session_hourly","metric_catalog_dimension")) repository.sql().update("DELETE FROM "+table);
        repository.sql().update("UPDATE metric_capture_state SET enabled=TRUE,first_capture_at=NULL WHERE id=1");
        properties=new MetricsProperties(); properties.setEnabled(true); properties.setBootstrapKey(Base64.getEncoder().encodeToString(new byte[32]));
        sessions=new MetricsSessionService(repository,properties,new MetricsBootstrapLimiter());
        ingestion=new MetricsIngestionService(repository,properties);
        searches=new MetricsSearchService(repository,properties,new SearchTermNormalizer());
        repository.sql().update("INSERT IGNORE INTO categories(id,nombre,nombre_normalizado,icono,activo,created_at,updated_at) VALUES(9901,'Material','material-metrics','brick',TRUE,NOW(),NOW())");
        repository.sql().update("INSERT IGNORE INTO subcategories(id,category_id,nombre,nombre_normalizado,parent_subcategory_id,created_at,updated_at) VALUES(9902,9901,'Hijo','hijo-metrics',NULL,NOW(),NOW()),(9903,9901,'Nieto','nieto-metrics',9902,NOW(),NOW())");
        repository.sql().update("INSERT IGNORE INTO products(id,category_id,nombre,activo,destacado,created_at,updated_at) VALUES(9901,9901,'Producto',TRUE,FALSE,NOW(),NOW())");
        repository.sql().update("INSERT IGNORE INTO product_variants(id,product_id,precio_referencia,disponible,activo,created_at,updated_at) VALUES(9901,9901,100,TRUE,TRUE,NOW(),NOW())");
    }
    @AfterEach void close() { database.close(); }
    String id() { return UUID.randomUUID().toString(); }
    MetricsSessionService.Resolved active() {
        var session=sessions.resolve(null,id(),NOW,NOW);
        sessions.confirm(session.cookie(),session.body().sessionRef(),NOW,NOW);
        return session;
    }
    long count(String table,String field) { return repository.sql().queryForObject("SELECT COALESCE(SUM("+field+"),0) FROM "+table,Long.class); }
    MetricsEventRequest product(String ref,String id,Instant at) { return new MetricsEventRequest(id,ref,at,"PRODUCT_VIEW",9901L,null,null); }
    void concurrent(int count,java.util.function.IntConsumer action) throws Exception {
        try(var executor=Executors.newFixedThreadPool(2)) {
            var jobs=new ArrayList<Future<?>>();
            for(int i=0;i<count;i++) { final int index=i; jobs.add(executor.submit(()->action.accept(index))); }
            for(var job:jobs) job.get(30,TimeUnit.SECONDS);
        }
    }
    @Test void bootstrapRecoveryAndConcurrentConfirmationCountOnce() throws Exception {
        String bootstrap=id(); var a=sessions.resolve(null,bootstrap,NOW,NOW);
        var b=sessions.resolve(null,bootstrap,NOW,NOW.plusSeconds(1));
        assertThat(a.cookie()).isEqualTo(b.cookie()); assertThat(a.body().sessionRef()).isEqualTo(b.body().sessionRef());
        assertThat(count("metric_session_hourly","session_count")).isZero();
        assertThatThrownBy(()->sessions.confirm(null,a.body().sessionRef(),NOW,NOW)).isInstanceOf(MetricsException.class);
        concurrent(2,i->sessions.confirm(a.cookie(),a.body().sessionRef(),NOW,NOW));
        assertThat(count("metric_session_hourly","session_count")).isEqualTo(1);
        assertThat(repository.sql().queryForObject("SELECT COUNT(*) FROM metric_bootstrap",Long.class)).isZero();
    }
    @Test void hundredDistinctSearchesAndHundredRetries() throws Exception {
        var s=active(); String ref=s.body().sessionRef();
        concurrent(100,i->searches.recordSearch(new MetricsSearchService.SearchActionContext(id(),NOW.toString(),ref,s.cookie(),"query"),"CEMENTO",1,NOW));
        assertThat(count("metric_search_daily","search_count")).isEqualTo(100);
        String action=id();
        concurrent(100,i->searches.recordSearch(new MetricsSearchService.SearchActionContext(action,NOW.toString(),ref,s.cookie(),"query"),"CEMENTO",0,NOW));
        assertThat(count("metric_search_daily","search_count")).isEqualTo(101);
        assertThat(count("metric_search_daily","empty_count")).isEqualTo(1);
        searches.recordSearch(new MetricsSearchService.SearchActionContext(action,NOW.toString(),ref,s.cookie(),"query"),"CEMENTO",99,NOW);
        assertThat(count("metric_search_daily","empty_count")).isEqualTo(1);
        searches.recordSearch(new MetricsSearchService.SearchActionContext(action,NOW.toString(),ref,s.cookie(),"changed request"),"otro",0,NOW);
        assertThat(count("metric_search_daily","search_count")).isEqualTo(101);
    }
    @Test void concurrentProductAndHierarchyDeduplicateEachNode() throws Exception {
        var s=active(); String ref=s.body().sessionRef();
        concurrent(2,i->ingestion.accept(s.cookie(),product(ref,id(),NOW),NOW));
        assertThat(count("metric_product_daily","session_count")).isEqualTo(1);
        concurrent(2,i->ingestion.accept(s.cookie(),new MetricsEventRequest(id(),ref,NOW,"CATEGORY_VIEW",null,null,i==0?9902L:9903L),NOW));
        assertThat(count("metric_category_daily","session_count")).isEqualTo(3);
        assertThat(repository.sql().queryForObject("SELECT session_count FROM metric_category_daily WHERE node_type='CATEGORY'",Long.class)).isEqualTo(1);
    }
    @Test void rollbackIncludesReceiptQuotaDimensionsAndAggregates() {
        var s=active(); var event=product(s.body().sessionRef(),id(),NOW);
        repository.sql().execute("CREATE TRIGGER metrics_test_failure BEFORE INSERT ON metric_product_daily FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='forced test rollback'");
        try { assertThatThrownBy(()->ingestion.accept(s.cookie(),event,NOW)).isInstanceOf(org.springframework.dao.DataAccessException.class); }
        finally { repository.sql().execute("DROP TRIGGER metrics_test_failure"); }
        assertThat(repository.sql().queryForObject("SELECT COUNT(*) FROM metric_event_receipt",Long.class)).isZero();
        assertThat(repository.sql().queryForObject("SELECT COUNT(*) FROM metric_entity_seen",Long.class)).isZero();
        assertThat(count("metric_rate_window","quantity")).isZero();
        ingestion.accept(s.cookie(),event,NOW);
        ingestion.accept(s.cookie(),event,NOW.plusSeconds(2));
        assertThat(count("metric_product_daily","session_count")).isEqualTo(1);
    }
    @Test void midnightExpiryLateDeliveryAndConflictingIdentity() {
        var s=active(); String ref=s.body().sessionRef(); String event=id();
        ingestion.accept(s.cookie(),product(ref,event,NOW),NOW);
        ingestion.accept(s.cookie(),product(ref,id(),NOW.plusSeconds(120)),NOW.plusSeconds(120));
        assertThat(count("metric_product_daily","session_count")).isEqualTo(1);
        assertThat(repository.sql().queryForObject("SELECT business_date FROM metric_product_daily",java.time.LocalDate.class)).isEqualTo(java.time.LocalDate.of(2026,11,17));
        assertThatThrownBy(()->ingestion.accept(s.cookie(),product(ref,event,NOW.plusSeconds(1)),NOW.plusSeconds(1))).isInstanceOf(MetricsException.class);
        assertThatThrownBy(()->ingestion.accept(s.cookie(),product(ref,id(),NOW),NOW.plusSeconds(301))).isInstanceOf(MetricsException.class);
        sessions.touch(s.cookie(),ref,NOW.plusSeconds(1799).plusMillis(999),NOW.plusSeconds(1800));
        assertThat(sessions.resolve(s.cookie(),id(),NOW.plusSeconds(1801),NOW.plusSeconds(1801)).body().sessionRef()).isEqualTo(ref);
    }
    @Test void exactInactivityCutCreatesSuccessorAndDoesNotReassignEvents() {
        var old=active(); var next=sessions.resolve(old.cookie(),id(),NOW.plusSeconds(1800),NOW.plusSeconds(1800));
        assertThat(next.body().sessionRef()).isNotEqualTo(old.body().sessionRef());
        sessions.confirm(next.cookie(),next.body().sessionRef(),NOW.plusSeconds(1800),NOW.plusSeconds(1800));
        ingestion.accept(next.cookie(),product(old.body().sessionRef(),id(),NOW.plusSeconds(1790)),NOW.plusSeconds(1801));
        assertThat(count("metric_session_hourly","session_count")).isEqualTo(2);
        assertThatThrownBy(()->ingestion.accept(next.cookie(),product(old.body().sessionRef(),id(),NOW.plusSeconds(1800)),NOW.plusSeconds(1801))).isInstanceOf(MetricsException.class);
    }
    @Test void disabledCaptureDoesNotWriteAndInvalidSearchMetadataDoesNotThrow() {
        properties.setEnabled(false);
        assertThat(sessions.resolve(null,null,null,NOW).body().status()).isEqualTo("DISABLED");
        ingestion.accept(null,null,NOW);
        searches.recordSearch(null,"cemento",0,NOW);
        properties.setEnabled(true);
        searches.recordSearch(new MetricsSearchService.SearchActionContext("bad","bad","bad",null,"bad"),"cemento",0,NOW);
        assertThat(count("metric_search_daily","search_count")).isZero();
    }
    @Test void keyRotationDiscardsOnlyPendingBootstrap() {
        var confirmed=active(); String bootstrap=id(); var pending=sessions.resolve(null,bootstrap,NOW,NOW);
        byte[] key=new byte[32]; Arrays.fill(key,(byte)1); properties.setBootstrapKey(Base64.getEncoder().encodeToString(key));
        var replacement=sessions.resolve(null,bootstrap,NOW,NOW);
        assertThat(replacement.body().sessionRef()).isNotEqualTo(pending.body().sessionRef());
        assertThat(repository.byRef(pending.body().sessionRef(),false)).isNull();
        assertThat(sessions.resolve(confirmed.cookie(),id(),NOW,NOW).body().sessionRef()).isEqualTo(confirmed.body().sessionRef());
        assertThat(count("metric_session_hourly","session_count")).isEqualTo(1);
    }
    @Test void eventQuotaAllowsDuplicatesBeforeChargingAndRejectsInvalidPayloads() {
        var s=active(); String ref=s.body().sessionRef(); var repeated=product(ref,id(),NOW);
        ingestion.accept(s.cookie(),repeated,NOW);
        for(int i=1;i<120;i++) ingestion.accept(s.cookie(),product(ref,id(),NOW),NOW);
        ingestion.accept(s.cookie(),repeated,NOW);
        assertThatThrownBy(()->ingestion.accept(s.cookie(),product(ref,id(),NOW),NOW)).isInstanceOfSatisfying(MetricsException.class,e->assertThat(e.status).isEqualTo(429));
        assertThat(count("metric_rate_window","quantity")).isEqualTo(120);
        assertThat(count("metric_product_daily","session_count")).isEqualTo(1);
        var other=active();
        for(var invalid:List.of(new MetricsEventRequest(id(),other.body().sessionRef(),NOW,"SEARCH",null,null,null),
                new MetricsEventRequest(id(),other.body().sessionRef(),NOW,"PRODUCT_VIEW",-1L,null,null),
                new MetricsEventRequest(id(),other.body().sessionRef(),NOW,"CATEGORY_VIEW",null,42L,9903L))) {
            assertThatThrownBy(()->ingestion.accept(other.cookie(),invalid,NOW)).isInstanceOfSatisfying(MetricsException.class,e->assertThat(e.status).isEqualTo(400));
        }
    }
    @Test void simultaneousFirstBootstrapCreatesOneSession() throws Exception {
        String bootstrap=id(); var results=new ConcurrentLinkedQueue<MetricsSessionService.Resolved>();
        concurrent(2,i->results.add(sessions.resolve(null,bootstrap,NOW,NOW)));
        assertThat(results.stream().map(r->r.body().sessionRef()).distinct()).hasSize(1);
        assertThat(repository.sql().queryForObject("SELECT COUNT(*) FROM metric_session",Long.class)).isEqualTo(1);
    }
    @Test void sqlLockTimeoutRollsBackMetricsWithoutHoldingCatalogPool() throws Exception {
        var s=active(); String ref=s.body().sessionRef();
        try(var connection=java.sql.DriverManager.getConnection(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword())) {
            connection.setAutoCommit(false);
            try(var stmt=connection.prepareStatement("SELECT * FROM metric_session WHERE session_ref=? FOR UPDATE")) { stmt.setString(1,ref); stmt.executeQuery().close(); }
            long started=System.nanoTime();
            searches.recordSearch(new MetricsSearchService.SearchActionContext(id(),NOW.toString(),ref,s.cookie(),"query"),"cemento",0,NOW);
            assertThat(java.time.Duration.ofNanos(System.nanoTime()-started)).isLessThan(java.time.Duration.ofSeconds(3));
            connection.rollback();
        }
        assertThat(count("metric_search_daily","search_count")).isZero();
    }
    @Test void productWithoutPublicDetailDoesNotCount() {
        var s=active();
        repository.sql().update("UPDATE product_variants SET activo=FALSE WHERE id=9901");
        try {
            assertThatThrownBy(()->ingestion.accept(s.cookie(),product(s.body().sessionRef(),id(),NOW),NOW))
                    .isInstanceOfSatisfying(MetricsException.class,e->assertThat(e.status).isEqualTo(400));
            assertThat(count("metric_product_daily","session_count")).isZero();
        } finally { repository.sql().update("UPDATE product_variants SET activo=TRUE WHERE id=9901"); }
    }
}
