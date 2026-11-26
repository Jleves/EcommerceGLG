package com.ashenox.starter.metrics;

import com.ashenox.starter.auth.cookie.AuthCookieService;
import com.ashenox.starter.auth.session.service.AuthSessionService;
import com.ashenox.starter.catalog.category.dto.UpdateCategoryRequest;
import com.ashenox.starter.catalog.category.service.CategoryService;
import com.ashenox.starter.catalog.product.dto.UpdateProductRequest;
import com.ashenox.starter.catalog.product.service.ProductService;
import com.ashenox.starter.catalog.subcategory.dto.UpdateSubcategoryRequest;
import com.ashenox.starter.catalog.subcategory.service.SubcategoryService;
import com.ashenox.starter.metrics.dto.MetricsEventRequest;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Entity;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Hour;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Subcategory;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Term;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Totals;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Weekday;
import com.ashenox.starter.metrics.service.MetricsException;
import com.ashenox.starter.metrics.service.MetricsIngestionService;
import com.ashenox.starter.metrics.service.MetricsReportService;
import com.ashenox.starter.metrics.service.MetricsRetentionJob;
import com.ashenox.starter.metrics.service.MetricsSearchService;
import com.ashenox.starter.metrics.service.MetricsSessionService;
import com.ashenox.starter.security.jwt.JWTUtil;
import com.ashenox.starter.user.model.Role;
import com.ashenox.starter.user.model.User;
import com.ashenox.starter.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static com.ashenox.starter.metrics.repository.MetricsRepository.utc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "metrics.enabled=true",
        "metrics.bootstrap-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@DirtiesContext
@Testcontainers
class MetricsTanda3MySqlTest {
    private static final Instant NOW = Instant.parse("2026-11-19T04:00:00Z");
    private static final String DAY = "2026-11-19";
    private static final String YESTERDAY = "2026-11-18";
    private static final long ROOT = 9001;
    private static final long OTHER_ROOT = 9002;
    private static final long PARENT = 9003;
    private static final long LEAF = 9004;
    private static final long PRODUCT = 9005;
    private static final long SECOND_PRODUCT = 9006;

    @TestConfiguration(proxyBeanMethods = false)
    static class MySqlTestConfiguration {
        @Bean
        @ServiceConnection
        MySQLContainer mysqlContainer() {
            return new MySQLContainer("mysql:8.4")
                    .withUrlParam("rewriteBatchedStatements", "true")
                    .withCommand("--log-bin-trust-function-creators=1");
        }

        @Bean
        DynamicPropertyRegistrar metricsDataSourceProperties(MySQLContainer mysql) {
            // MetricsDatabase reads these properties to configure its private pool.
            return registry -> {
                registry.add("spring.datasource.url", mysql::getJdbcUrl);
                registry.add("spring.datasource.username", mysql::getUsername);
                registry.add("spring.datasource.password", mysql::getPassword);
            };
        }
    }

    @Autowired JdbcTemplate sql;
    @Autowired MetricsSessionService sessions;
    @Autowired MetricsIngestionService ingestion;
    @Autowired MetricsSearchService searches;
    @Autowired MetricsReportService reports;
    @Autowired MetricsRetentionJob retention;
    @Autowired CategoryService categories;
    @Autowired SubcategoryService subcategories;
    @Autowired ProductService products;
    @Autowired PlatformTransactionManager transactions;
    @Autowired MockMvc mvc;
    @Autowired JWTUtil jwt;
    @Autowired UserRepository users;
    @Autowired AuthSessionService authSessions;
    @MockitoBean(name = "metricsClock") Clock clock;

    @BeforeEach
    void cleanDatabase() {
        when(clock.instant()).thenReturn(NOW);
        for (String table : List.of("metric_bootstrap", "metric_rate_window", "metric_event_receipt",
                "metric_entity_seen", "metric_session", "metric_search_daily", "metric_category_daily",
                "metric_product_daily", "metric_session_hourly", "metric_catalog_dimension")) {
            sql.update("DELETE FROM " + table);
        }
        sql.update("UPDATE metric_capture_state SET first_capture_at=NULL,enabled=TRUE WHERE id=1");
        sql.update("DELETE FROM product_variants WHERE product_id IN (?,?)", PRODUCT, SECOND_PRODUCT);
        sql.update("DELETE FROM products WHERE id IN (?,?)", PRODUCT, SECOND_PRODUCT);
        sql.update("DELETE FROM subcategories WHERE id=?", LEAF);
        sql.update("DELETE FROM subcategories WHERE id=?", PARENT);
        sql.update("DELETE FROM categories WHERE id IN (?,?)", ROOT, OTHER_ROOT);
    }

    @Test
    void reportRanksIndependentlyWithExactTotalsAndBusinessTimeBuckets() {
        seedCatalog(true);
        seedProduct(SECOND_PRODUCT, ROOT, "Segundo producto");
        Instant beforeMidnight = Instant.parse("2026-11-19T02:59:00Z");
        Instant afterMidnight = beforeMidnight.plusSeconds(120);
        var visitor = active(beforeMidnight);
        viewProduct(visitor, id(), beforeMidnight);
        viewProduct(visitor, id(), afterMidnight);
        ingestion.accept(visitor.cookie(), new MetricsEventRequest(id(), visitor.body().sessionRef(), afterMidnight,
                "PRODUCT_VIEW", SECOND_PRODUCT, null, null), afterMidnight);
        viewCategory(visitor, id(), ROOT, LEAF, afterMidnight);
        for (String term : List.of("HORMIGÓN", "hormigon", "año", "ano")) {
            String searchId = id();
            var context = new MetricsSearchService.SearchActionContext(searchId, afterMidnight.toString(),
                    visitor.body().sessionRef(), visitor.cookie(), "report-fixture");
            searches.recordSearch(context, term, term.equals("año") ? 2 : 0, afterMidnight);
            searches.recordSearch(context, term, 0, afterMidnight);
        }

        for (int i = 1; i <= 24; i++) {
            long node = 100 + i;
            sql.update("INSERT INTO metric_search_daily VALUES(?,?,2,1)", DAY, "x%02d".formatted(i));
            for (String type : List.of("PRODUCT", "CATEGORY", "SUBCATEGORY")) {
                sql.update("INSERT INTO metric_catalog_dimension VALUES(?,?,?,FALSE)", type, node, "name " + node);
            }
            sql.update("INSERT INTO metric_product_daily VALUES(?,?,1)", DAY, node);
            sql.update("INSERT INTO metric_category_daily VALUES(?,'CATEGORY',?,?,0,0,1)", DAY, node, node);
            sql.update("INSERT INTO metric_category_daily VALUES(?,'SUBCATEGORY',?,?,0,1,1)", DAY, node, ROOT);
        }
        sql.update("INSERT INTO metric_session_hourly VALUES(?,8,3)", DAY);

        var summary = reports.summary(YESTERDAY, DAY, null, null);
        assertThat(summary.totals()).isEqualTo(new Totals(4, 52, 27));
        assertThat(summary.hours()).hasSize(24).contains(new Hour(23, 1), new Hour(8, 3), new Hour(0, 0));
        assertThat(summary.weekdays()).hasSize(7).contains(new Weekday(3, 1), new Weekday(4, 3), new Weekday(1, 0));
        assertThat(summary.searches()).hasSize(20).startsWith(new Term("hormigon", 2), new Term("x01", 2));
        assertThat(summary.emptySearches()).hasSize(20)
                .startsWith(new Term("hormigon", 2), new Term("ano", 1), new Term("x01", 1))
                .endsWith(new Term("x18", 1));
        assertThat(summary.products()).hasSize(20).extracting(Entity::id).startsWith(101L, 102L).endsWith(120L);
        assertThat(summary.categories()).hasSize(20).extracting(Entity::id).startsWith(101L, 102L).endsWith(120L);
        assertThat(summary.subcategories()).isEmpty();
        var thursday = reports.summary(DAY, DAY, null, null);
        assertThat(thursday.products()).hasSize(20);
        assertThat(reports.summary(YESTERDAY, YESTERDAY, null, null).products())
                .containsExactly(new Entity(PRODUCT, "Producto original", false, 1));
        assertThat(count("SELECT SUM(session_count) FROM metric_product_daily WHERE product_id=? AND business_date=?",
                SECOND_PRODUCT, DAY)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM metric_product_daily WHERE product_id=? AND business_date=?", PRODUCT, DAY))
                .isZero();

        var firstLevel = reports.summary(DAY, DAY, ROOT, null);
        assertThat(firstLevel.totals()).isEqualTo(thursday.totals());
        assertThat(firstLevel.searches()).isEqualTo(thursday.searches());
        assertThat(firstLevel.products()).isEqualTo(thursday.products());
        assertThat(firstLevel.categories()).containsExactly(new Entity(ROOT, "Raíz original", false, 1));
        assertThat(firstLevel.subcategories()).hasSize(20).allMatch(row -> row.level() == 1 && row.parentId() == ROOT);
        assertThat(reports.summary(DAY, DAY, ROOT, PARENT).subcategories())
                .containsExactly(new Subcategory(LEAF, PARENT, 2, "Hoja original", false, 1));
        assertThatThrownBy(() -> reports.summary(DAY, DAY, ROOT, LEAF)).isInstanceOf(MetricsException.class);
    }

    @Test
    void historicalNamesSurviveRenamesAndPhysicalDeletionWithNoInterveningVisit() {
        seedCatalog(false);
        var visitor = active(NOW);
        viewCategory(visitor, id(), ROOT, LEAF, NOW);
        viewProduct(visitor, id(), NOW);

        categories.update(ROOT, new UpdateCategoryRequest("Raíz definitiva", null, "brick"));
        subcategories.update(PARENT, new UpdateSubcategoryRequest("Padre definitivo", null));
        subcategories.update(LEAF, new UpdateSubcategoryRequest("Hoja definitiva", null));
        var product = new UpdateProductRequest();
        product.setNombre("Producto definitivo");
        product.setCategoriaId(OTHER_ROOT);
        products.update(PRODUCT, product);

        subcategories.delete(LEAF);
        subcategories.delete(PARENT);
        categories.delete(ROOT);
        products.deactivate(PRODUCT);

        var firstLevel = reports.summary(DAY, DAY, ROOT, null);
        assertThat(firstLevel.products()).containsExactly(new Entity(PRODUCT, "Producto definitivo", false, 1));
        assertThat(firstLevel.categories()).containsExactly(new Entity(ROOT, "Raíz definitiva", true, 1));
        assertThat(firstLevel.subcategories()).containsExactly(new Subcategory(PARENT, ROOT, 1, "Padre definitivo", true, 1));
        assertThat(reports.summary(DAY, DAY, ROOT, PARENT).subcategories())
                .containsExactly(new Subcategory(LEAF, PARENT, 2, "Hoja definitiva", true, 1));
        assertThat(count("SELECT COUNT(*) FROM categories WHERE id=?", ROOT)).isZero();
        assertThat(count("SELECT COUNT(*) FROM subcategories WHERE id IN (?,?)", PARENT, LEAF)).isZero();
        assertThat(count("SELECT COUNT(*) FROM metric_category_daily")).isEqualTo(3);
    }

    @Test
    void aVisitKeepsItsOriginalRouteAndTheSameIdCanAppearUnderAnotherParentLater() {
        seedCatalog(true);
        var original = active(NOW);
        viewCategory(original, id(), ROOT, LEAF, NOW);
        // V1 catalog mutations do not offer reparenting. Simulate a topology
        // change at the storage boundary to verify historical attribution.
        sql.update("UPDATE subcategories SET category_id=? WHERE id IN (?,?)", OTHER_ROOT, PARENT, LEAF);
        viewCategory(original, id(), OTHER_ROOT, LEAF, NOW.plusSeconds(1));
        var newVisitor = active(NOW.plusSeconds(2));
        viewCategory(newVisitor, id(), OTHER_ROOT, LEAF, NOW.plusSeconds(2));
        for (long category : List.of(ROOT, OTHER_ROOT)) {
            assertThat(reports.summary(DAY, DAY, category, PARENT).subcategories())
                    .containsExactly(new Subcategory(LEAF, PARENT, 2, "Hoja original", false, 1));
        }
        assertThat(count("SELECT SUM(session_count) FROM metric_category_daily WHERE node_id=?", PARENT)).isEqualTo(2);
    }

    @Test
    void aChildVisitProvesThePathWhenItsAncestorsWereOnlyCountedOnThePreviousDay() {
        seedCatalog(true);
        Instant beforeMidnight = Instant.parse("2026-11-19T02:59:00Z");
        Instant afterMidnight = beforeMidnight.plusSeconds(120);
        var visitor = active(beforeMidnight);
        viewCategory(visitor, id(), ROOT, PARENT, beforeMidnight);
        viewCategory(visitor, id(), ROOT, LEAF, afterMidnight);

        var day = reports.summary(DAY, DAY, ROOT, PARENT);
        assertThat(day.categories()).isEmpty();
        assertThat(day.subcategories()).containsExactly(new Subcategory(LEAF, PARENT, 2, "Hoja original", false, 1));
    }

    @Test
    void signedAdministrativeSessionsCanReadMetricsUntilRevoked() throws Exception {
        String path = "/api/admin/metrics/summary";
        var visitor = active(NOW);
        sql.update("INSERT INTO metric_search_daily VALUES(?,'cemento',7,1)", DAY);
        for (Role role : List.of(Role.USER, Role.ADMIN, Role.SUPER_ADMIN)) {
            User user = users.saveAndFlush(User.builder().email(id() + "@example.com")
                    .passwordHash("test-hash").role(role).enabled(true).build());
            var auth = authSessions.createSession(user);
            Cookie access = new Cookie(AuthCookieService.ACCESS_TOKEN, jwt.generateToken(user.getId(), auth.session().getId()));
            if (role == Role.USER) {
                mvc.perform(get(path).cookie(access)).andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.searches").doesNotExist());
            } else {
                mvc.perform(get(path).cookie(access)).andExpect(status().isOk())
                        .andExpect(jsonPath("$.searches[0].term").value("cemento"))
                        .andExpect(jsonPath("$.totals.sessions").value(1))
                        .andExpect(jsonPath("$.sessionRef").doesNotExist())
                        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                                .string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(visitor.body().sessionRef()))));
                authSessions.revokeAllForUser(user.getId());
                mvc.perform(get(path).cookie(access)).andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.searches").doesNotExist());
            }
        }
    }

    @Test
    void publicSearchKeepsThe160UnitLimitAndReportsTheCompleteTerm() throws Exception {
        var visitor = active(NOW);
        String publicProducts = "/api/public/products";
        String term = "a".repeat(160);
        var metricsCookie = new Cookie("GLG_METRICS", visitor.cookie());
        mvc.perform(get(publicProducts).param("q", term).cookie(metricsCookie)
                        .header("X-Metrics-Search-Id", id()).header("X-Metrics-Occurred-At", NOW.toString())
                        .header("X-Metrics-Session", visitor.body().sessionRef()))
                .andExpect(status().isOk());
        mvc.perform(get(publicProducts).param("q", term + "b").cookie(metricsCookie)
                        .header("X-Metrics-Search-Id", id()).header("X-Metrics-Occurred-At", NOW.toString())
                        .header("X-Metrics-Session", visitor.body().sessionRef()))
                .andExpect(status().isBadRequest());

        var summary = reports.summary(DAY, DAY, null, null);
        assertThat(summary.searches()).containsExactly(new Term(term, 1));
        assertThat(summary.emptySearches()).containsExactly(new Term(term, 1));
    }

    @Test
    void failedDimensionWriteRollsBackCatalogRenameAndDeletion() {
        seedCatalog(true);
        var visitor = active(NOW);
        viewCategory(visitor, id(), ROOT, LEAF, NOW);
        sql.execute("""
                CREATE TRIGGER metric_dimension_test_failure BEFORE UPDATE ON metric_catalog_dimension
                FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'deliberate metrics test failure'
                """);
        try {
            assertThatThrownBy(() -> categories.update(ROOT, new UpdateCategoryRequest("Nuevo", null, "brick")))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> subcategories.delete(LEAF)).isInstanceOf(DataAccessException.class);
        } finally {
            sql.execute("DROP TRIGGER metric_dimension_test_failure");
        }
        assertThat(sql.queryForObject("SELECT nombre FROM categories WHERE id=?", String.class, ROOT)).isEqualTo("Raíz original");
        assertThat(count("SELECT COUNT(*) FROM subcategories WHERE id=?", LEAF)).isEqualTo(1);
        assertThat(reports.summary(DAY, DAY, ROOT, PARENT).subcategories())
                .containsExactly(new Subcategory(LEAF, PARENT, 2, "Hoja original", false, 1));
    }

    @Test
    void captureWaitsForTheCatalogNameAndCannotOverwriteTheChange() throws Exception {
        seedCatalog(true);
        var visitor = active(NOW);
        var renamed = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<?> rename = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                subcategories.update(LEAF, new UpdateSubcategoryRequest("Hoja nueva", null));
                renamed.countDown();
                await(release);
            }));
            try {
                await(renamed);
                var started = new CountDownLatch(1);
                Future<?> view = executor.submit(() -> {
                    started.countDown();
                    viewCategory(visitor, id(), ROOT, LEAF, NOW);
                });
                await(started);
                assertThatThrownBy(() -> view.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                release.countDown();
                view.get(10, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
            rename.get(10, TimeUnit.SECONDS);
        }
        assertThat(reports.summary(DAY, DAY, ROOT, PARENT).subcategories())
                .containsExactly(new Subcategory(LEAF, PARENT, 2, "Hoja nueva", false, 1));
    }

    @Test
    void aggregateRetentionKeepsItsExactFirstDayAndOnlyRemovesUnreferencedTombstones() throws Exception {
        LocalDate cutoff = LocalDate.parse("2025-11-20");
        LocalDate old = cutoff.minusDays(1);
        sql.update("UPDATE metric_capture_state SET first_capture_at=? WHERE id=1", utc(Instant.parse("2024-01-01T03:00:00Z")));
        for (var date : List.of(old, cutoff)) {
            sql.update("INSERT INTO metric_search_daily VALUES(?,'cal',2,1)", date);
            sql.update("INSERT INTO metric_product_daily VALUES(?,70,1)", date);
            sql.update("INSERT INTO metric_category_daily VALUES(?,'SUBCATEGORY',80,90,85,2,1)", date);
            sql.update("INSERT INTO metric_session_hourly VALUES(?,9,1)", date);
        }
        sql.update("""
                INSERT INTO metric_catalog_dimension VALUES
                  ('PRODUCT',70,'Con agregado',TRUE), ('PRODUCT',71,'Huérfano',TRUE),
                  ('PRODUCT',72,'Activo',FALSE), ('PRODUCT',73,'Con marca',TRUE),
                  ('SUBCATEGORY',80,'Hoja',TRUE), ('SUBCATEGORY',85,'Padre',TRUE), ('CATEGORY',90,'Raíz',TRUE)
                """);
        sql.update("INSERT INTO metric_entity_seen VALUES(?,'PRODUCT',73,?,0,0,0)", id(), cutoff);
        // Cover the next batch too. The report remains clipped to the policy before cleanup runs.
        for (int i = 0; i < 501; i++) {
            sql.update("INSERT INTO metric_search_daily VALUES(?,?,1,0)", old, "old" + i);
        }
        var before = reports.summary(old.toString(), cutoff.toString(), null, null);
        assertThat(before.retainedFrom()).isEqualTo(cutoff);
        assertThat(before.totals()).isEqualTo(new Totals(1, 2, 1));
        runTwoWorkers(() -> retention.purgeAggregates(NOW));
        retention.purgeAggregates(NOW);
        for (String table : List.of("metric_search_daily", "metric_product_daily", "metric_category_daily", "metric_session_hourly")) {
            assertThat(sql.queryForList("SELECT business_date FROM " + table, LocalDate.class)).containsExactly(cutoff);
        }
        assertThat(sql.queryForList("SELECT entity_id FROM metric_catalog_dimension ORDER BY entity_id", Long.class))
                .containsExactly(70L, 72L, 73L, 80L, 85L, 90L);
        assertThat(reports.summary(old.toString(), cutoff.toString(), null, null)).isEqualTo(before);
    }

    @Test
    void twoWorkersClearExpiredTemporariesAndKeepActiveAndRetryableSessions() throws Exception {
        seedCatalog(true);
        var longSession = active(NOW.minusSeconds(172_800));
        String activeRef = longSession.body().sessionRef();
        updateLastActivity(activeRef, NOW.minusSeconds(60));
        String eventId = id();
        viewProduct(longSession, eventId, NOW.minusSeconds(30));

        var expired = active(NOW.minusSeconds(2_401));
        String expiredRef = expired.body().sessionRef();
        var atDeadline = active(NOW.minusSeconds(2_400));
        updateLastActivity(atDeadline.body().sessionRef(), NOW.minusSeconds(2_400));
        var retry = active(NOW.minusSeconds(3_000));
        String retryRef = retry.body().sessionRef();
        sql.update("INSERT INTO metric_event_receipt VALUES(?,?,'SEARCH',?,?,?)",
                retryRef, id(), "a".repeat(64), utc(NOW.minusSeconds(60)), utc(NOW.plusSeconds(540)));
        sql.update("UPDATE metric_session SET predecessor=? WHERE session_ref=?", expiredRef, activeRef);
        for (int i = 0; i < 501; i++) {
            sql.update("INSERT INTO metric_entity_seen VALUES(?,'PRODUCT',?,?,0,0,0)", expiredRef, i + 1, DAY);
        }
        var pending = sessions.resolve(null, id(), NOW.minusSeconds(301), NOW.minusSeconds(301));
        String bootstrapId = id();
        var pendingAtDeadline = sessions.resolve(null, bootstrapId, NOW.minusSeconds(300), NOW.minusSeconds(300));
        long aggregateCount = count("SELECT SUM(session_count) FROM metric_session_hourly");

        runTwoWorkers(() -> retention.purgeTemporary(NOW));
        retention.purgeTemporary(NOW);
        assertThat(sql.queryForList("SELECT session_ref FROM metric_session", String.class))
                .containsExactlyInAnyOrder(activeRef, atDeadline.body().sessionRef(), retryRef, pendingAtDeadline.body().sessionRef());
        assertThat(count("SELECT COUNT(*) FROM metric_bootstrap WHERE session_ref=?", pending.body().sessionRef())).isZero();
        assertThat(count("SELECT COUNT(*) FROM metric_entity_seen WHERE session_ref=?", expiredRef)).isZero();
        assertThat(count("SELECT COUNT(*) FROM metric_entity_seen WHERE session_ref=?", activeRef)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM metric_event_receipt WHERE session_ref=?", retryRef)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT predecessor FROM metric_session WHERE session_ref=?", String.class, activeRef)).isNull();
        assertThat(count("SELECT SUM(session_count) FROM metric_session_hourly")).isEqualTo(aggregateCount);
        assertThat(sessions.resolve(null, bootstrapId, NOW.minusSeconds(300), NOW).cookie())
                .isEqualTo(pendingAtDeadline.cookie());
        ingestion.accept(longSession.cookie(), new MetricsEventRequest(eventId, activeRef, NOW.minusSeconds(30),
                "PRODUCT_VIEW", PRODUCT, null, null), NOW);
        assertThat(count("SELECT SUM(session_count) FROM metric_product_daily")).isEqualTo(1);
        retention.purgeTemporary(NOW.plusSeconds(541));
        assertThat(count("SELECT COUNT(*) FROM metric_event_receipt WHERE session_ref=?", retryRef)).isZero();
        assertThat(count("SELECT COUNT(*) FROM metric_session WHERE session_ref=?", retryRef)).isZero();
        assertThat(count("SELECT COUNT(*) FROM metric_rate_window")).isZero();
    }

    @Test
    void cleanupSkipsLockedSessionAndRechecksItAfterRenewal() throws Exception {
        seedCatalog(true);
        Instant earlier = NOW.minusSeconds(2_401);
        var visitor = active(earlier);
        String ref = visitor.body().sessionRef();
        viewProduct(visitor, id(), earlier);
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<?> renewal = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                sql.queryForObject("SELECT session_ref FROM metric_session WHERE session_ref=? FOR UPDATE", String.class, ref);
                updateLastActivity(ref, NOW.minusSeconds(900));
                locked.countDown();
                await(release);
            }));
            try {
                await(locked);
                executor.submit(() -> retention.purgeTemporary(NOW)).get(5, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
            renewal.get(10, TimeUnit.SECONDS);
        }
        retention.purgeTemporary(NOW);
        assertThat(count("SELECT COUNT(*) FROM metric_session WHERE session_ref=?", ref)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM metric_entity_seen WHERE session_ref=?", ref)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM metric_event_receipt WHERE session_ref=?", ref)).isEqualTo(1);
    }

    @Test
    void explainsSelectiveReportAndMaintenanceLookups() {
        LocalDate start = LocalDate.parse("2026-08-22");
        var daily = new ArrayList<Object[]>();
        var search = new ArrayList<Object[]>();
        var views = new ArrayList<Object[]>();
        var bootstrap = new ArrayList<Object[]>();
        for (int day = 0; day < 90; day++) {
            var date = start.plusDays(day);
            for (int category = 1; category <= 40; category++) {
                long parent = 100L + category;
                long node = 1_000L + category;
                daily.add(new Object[]{date, node, category, parent});
                search.add(new Object[]{date, "term" + category});
                views.add(new Object[]{id(), node, date, category, parent});
            }
            bootstrap.add(new Object[]{id(), id(), new byte[48], new byte[12], utc(NOW.plusSeconds(day))});
        }
        sql.batchUpdate("INSERT INTO metric_category_daily VALUES(?,'SUBCATEGORY',?,?,?,2,1)", daily);
        sql.batchUpdate("INSERT INTO metric_search_daily VALUES(?,?,1,0)", search);
        sql.batchUpdate("INSERT INTO metric_entity_seen VALUES(?,'SUBCATEGORY',?,?,?,?,2)", views);
        sql.batchUpdate("INSERT INTO metric_bootstrap VALUES(?,?,?,?,?)", bootstrap);
        sql.execute("ANALYZE TABLE metric_category_daily,metric_search_daily,metric_entity_seen,metric_bootstrap");

        var searchPlan = explain("search-range", """
                SELECT normalized_term,SUM(search_count) AS total FROM metric_search_daily
                WHERE business_date>='2026-11-17' AND business_date<'2026-11-20'
                GROUP BY normalized_term ORDER BY total DESC,normalized_term LIMIT 20
                """);
        var childrenPlan = explain("subcategory-drilldown", """
                SELECT node_id,SUM(session_count) AS total FROM metric_category_daily
                WHERE category_id=20 AND parent_subcategory_id=120
                  AND business_date>='2026-11-01' AND business_date<'2026-11-20' AND level=2
                GROUP BY node_id ORDER BY total DESC,node_id LIMIT 20
                """);
        var purgePlan = explain("session-bootstrap-cleanup", "SELECT bootstrap_id FROM metric_bootstrap WHERE session_ref=?",
                bootstrap.getFirst()[1]);
        var dimensionSeenPlan = explain("dimension-temporary-reference",
                "SELECT 1 FROM metric_entity_seen WHERE entity_type='SUBCATEGORY' AND entity_id=1020");
        var dimensionParentPlan = explain("dimension-aggregate-parent",
                "SELECT 1 FROM metric_category_daily WHERE parent_subcategory_id=120");
        assertThat(searchPlan.get("key")).isEqualTo("PRIMARY");
        assertThat(childrenPlan.get("type")).isIn("range", "ref", "index_merge");
        assertThat(((Number) childrenPlan.get("rows")).longValue()).isPositive().isLessThan(120);
        assertThat(purgePlan.get("key")).isEqualTo("idx_metric_bootstrap_session");
        assertThat(dimensionSeenPlan.get("key")).isEqualTo("idx_metric_seen_entity");
        assertThat(dimensionParentPlan.get("key")).isEqualTo("idx_metric_category_parent");
    }

    private java.util.Map<String, Object> explain(String queryName, String query, Object... arguments) {
        var plan = sql.queryForMap("EXPLAIN " + query, arguments);
        System.out.printf("%s: access=%s key=%s rows=%s%n", queryName, plan.get("type"), plan.get("key"), plan.get("rows"));
        return plan;
    }

    private void seedCatalog(boolean sameRootForProduct) {
        sql.update("""
                INSERT INTO categories(id,nombre,nombre_normalizado,icono,activo,created_at,updated_at)
                VALUES (?,'Raíz original','raiz-original','brick',TRUE,NOW(),NOW()),
                       (?,'Otra raíz','otra-raiz','brick',TRUE,NOW(),NOW())
                """, ROOT, OTHER_ROOT);
        sql.update("""
                INSERT INTO subcategories(id,category_id,nombre,nombre_normalizado,parent_subcategory_id,created_at,updated_at)
                VALUES (?,?,'Padre original','padre-original',NULL,NOW(),NOW()),
                       (?,?,'Hoja original','hoja-original',?,NOW(),NOW())
                """, PARENT, ROOT, LEAF, ROOT, PARENT);
        seedProduct(PRODUCT, sameRootForProduct ? ROOT : OTHER_ROOT, "Producto original");
    }

    private void seedProduct(long productId, long categoryId, String name) {
        sql.update("""
                INSERT INTO products(id,category_id,nombre,activo,destacado,created_at,updated_at)
                VALUES (?,?,?,TRUE,FALSE,NOW(),NOW())
                """, productId, categoryId, name);
        sql.update("""
                INSERT INTO product_variants(id,product_id,precio_referencia,disponible,activo,created_at,updated_at)
                VALUES (?,?,100,TRUE,TRUE,NOW(),NOW())
                """, productId, productId);
    }

    private void viewCategory(MetricsSessionService.Resolved session, String event, long category, long leaf, Instant at) {
        ingestion.accept(session.cookie(), new MetricsEventRequest(event, session.body().sessionRef(), at,
                "CATEGORY_VIEW", null, category, leaf), at);
    }

    private void viewProduct(MetricsSessionService.Resolved session, String event, Instant at) {
        ingestion.accept(session.cookie(), new MetricsEventRequest(event, session.body().sessionRef(), at,
                "PRODUCT_VIEW", PRODUCT, null, null), at);
    }

    private MetricsSessionService.Resolved active(Instant at) {
        var visitor = sessions.resolve(null, id(), at, at);
        sessions.confirm(visitor.cookie(), visitor.body().sessionRef(), at, at);
        return visitor;
    }

    private void updateLastActivity(String ref, Instant last) {
        sql.update("UPDATE metric_session SET last_activity_at=?,purge_after=? WHERE session_ref=?",
                utc(last), utc(last.plusSeconds(2_400)), ref);
        sql.update("UPDATE metric_event_receipt SET purge_after=GREATEST(purge_after,?) WHERE session_ref=?",
                utc(last.plusSeconds(2_400)), ref);
    }

    private long count(String query, Object... arguments) {
        return sql.queryForObject(query, Long.class, arguments);
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private void runTwoWorkers(Runnable job) throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(job);
            var second = executor.submit(job);
            first.get(20, TimeUnit.SECONDS);
            second.get(20, TimeUnit.SECONDS);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }
}
