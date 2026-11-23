package com.ashenox.starter.metrics;

import com.ashenox.starter.auth.session.service.AuthSessionService;
import com.ashenox.starter.catalog.subcategory.service.SubcategoryService;
import com.ashenox.starter.metrics.repository.MetricsRepository;
import com.ashenox.starter.shared.config.AppProperties;
import com.ashenox.starter.user.model.Role;
import com.ashenox.starter.user.model.User;
import com.ashenox.starter.user.repository.UserRepository;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Opt-in verification of React, browser cookies, Spring HTTP and disposable MySQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "metrics.enabled=true",
        "metrics.bootstrap-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "server.address=127.0.0.1"
})
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@Testcontainers
class MetricsBrowserIT {
    private static final Instant START = Instant.parse("2026-11-18T02:50:00Z");
    private static final Instant AFTER_MIDNIGHT = Instant.parse("2026-11-18T03:02:00Z");
    private static final Instant STAFF_START = Instant.parse("2026-11-18T04:15:00Z");
    private static final long ROOT = 9950;
    private static final long FIRST_LEVEL = 9951;
    private static final long SECOND_LEVEL = 9952;
    private static final long P1 = 9951;
    private static final long P2 = 9952;
    private static final String EMPTY_TERM = "zz-inexistente-t5";
    private static final String PASSWORD = "metrics-browser-test-password";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", MYSQL::getJdbcUrl);
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate sql;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired AuthSessionService authSessions;
    @Autowired AppProperties appProperties;
    @Autowired SubcategoryService subcategories;
    @Autowired MetricsRepository metrics;
    @MockitoBean(name = "metricsClock") Clock metricsClock;

    private final AtomicReference<Clock> clock = new AtomicReference<>(Clock.systemUTC());
    private final AtomicReference<LocalDateTime> captureStartedAt = new AtomicReference<>();

    @BeforeEach
    void resetMetrics() {
        when(metricsClock.instant()).thenAnswer(invocation -> clock.get().instant());
        for (String table : List.of("metric_bootstrap", "metric_rate_window", "metric_event_receipt",
                "metric_entity_seen", "metric_session", "metric_search_daily", "metric_category_daily",
                "metric_product_daily", "metric_session_hourly", "metric_catalog_dimension")) {
            sql.update("DELETE FROM " + table);
        }
        sql.update("UPDATE metric_capture_state SET first_capture_at=NULL,enabled=TRUE WHERE id=1");
        sql.update("DELETE FROM product_variants WHERE product_id IN (9901,9951,9952) OR product_id BETWEEN 9960 AND 9980");
        sql.update("DELETE FROM products WHERE id IN (9901,9951,9952) OR id BETWEEN 9960 AND 9980");
        sql.update("DELETE FROM subcategories WHERE id IN (9903,9904,9952)");
        sql.update("DELETE FROM subcategories WHERE id IN (9902,9951)");
        sql.update("DELETE FROM categories WHERE id IN (9901,9950)");
        for (Role role : Role.values()) {
            String email = role.name().toLowerCase(Locale.ROOT) + "@example.com";
            if (users.findByEmail(email).isEmpty()) {
                users.saveAndFlush(User.builder().email(email).passwordHash(passwords.encode(PASSWORD))
                        .role(role).enabled(true).build());
            }
        }
    }

    @Test
    void recordsOnlyConfirmedBrowserInteractions(@TempDir Path tmp) throws Exception {
        seed();
        runBrowser("metrics-interactions.mjs", tmp, Map.of());

        assertThat(count("SELECT COALESCE(SUM(session_count),0) FROM metric_session_hourly")).isEqualTo(5);
        assertThat(count("SELECT COUNT(*) FROM metric_session WHERE state='ACTIVE'")).isEqualTo(5);
        assertThat(count("SELECT COUNT(*) FROM metric_bootstrap b JOIN metric_session s USING (session_ref) WHERE s.state='ACTIVE'")).isZero();
        assertThat(count("SELECT SUM(session_count) FROM metric_product_daily WHERE product_id=9901")).isEqualTo(4);
        assertThat(sql.queryForList("SELECT session_count FROM metric_category_daily ORDER BY node_id", Long.class))
                .containsExactly(1L, 1L, 1L, 1L);
        assertThat(sql.queryForList("SELECT node_id FROM metric_category_daily ORDER BY node_id", Long.class))
                .containsExactly(9901L, 9902L, 9903L, 9904L);
        assertThat(count("SELECT SUM(search_count) FROM metric_search_daily WHERE normalized_term='cemento t2'")).isEqualTo(2);
        assertThat(count("SELECT SUM(empty_count) FROM metric_search_daily WHERE normalized_term='cemento t2'")).isZero();
        assertThat(count("SELECT SUM(search_count) FROM metric_search_daily WHERE normalized_term='zz-inexistente-t2'")).isEqualTo(1);
        assertThat(count("SELECT SUM(empty_count) FROM metric_search_daily WHERE normalized_term='zz-inexistente-t2'")).isEqualTo(1);
        assertThat(count("SELECT SUM(search_count) FROM metric_search_daily")).isEqualTo(3);
    }

    @Test
    void reconcilesBrowserMetricsWithMysqlAndAdministrativeReport(@TempDir Path tmp) throws Exception {
        seedLifecycle();
        var admin = users.findByEmail("admin@example.com").orElseThrow();
        var auth = authSessions.createSession(admin);
        String sessionId = auth.session().getId();
        byte[] key = Decoders.BASE64.decode(appProperties.getSecurity().getJwt().getSecret());
        var expired = accessToken(admin, sessionId, Instant.now().minusSeconds(60), key);
        var invalid = accessToken(admin, sessionId, Instant.now().plusSeconds(900), new byte[32]);
        var revoked = accessToken(admin, sessionId, Instant.now().plusSeconds(900), key);
        authSessions.revokeAllForUser(admin.getId());

        var screenshots = Files.createDirectories(Path.of("target/metrics-browser").toAbsolutePath());
        String controlKey = UUID.randomUUID().toString();
        HttpServer control = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        control.createContext("/", exchange -> {
            try (exchange) {
                if (!"POST".equals(exchange.getRequestMethod())
                        || !controlKey.equals(exchange.getRequestHeaders().getFirst("X-Test-Key"))) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                String result;
                int status = 200;
                try {
                    result = checkpoint(exchange.getRequestURI().getPath().substring(1),
                            new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                } catch (RuntimeException | AssertionError e) {
                    status = 500;
                    result = e.toString();
                }
                byte[] body = result.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        control.start();
        try {
            runBrowser("metrics-lifecycle.mjs", tmp, Map.of(
                    "METRICS_TEST_CONTROL", "http://127.0.0.1:" + control.getAddress().getPort(),
                    "METRICS_TEST_CONTROL_KEY", controlKey,
                    "METRICS_TEST_VISUAL_DIR", screenshots.toString(),
                    "METRICS_TEST_EXPIRED", expired, "METRICS_TEST_INVALID", invalid, "METRICS_TEST_REVOKED", revoked));
        } finally {
            control.stop(0);
            if (count("""
                    SELECT COUNT(*) FROM information_schema.tables
                    WHERE table_schema=DATABASE() AND table_name='metric_event_receipt_t5'
                    """) == 1) {
                sql.execute("RENAME TABLE metric_event_receipt_t5 TO metric_event_receipt");
            }
        }

        assertSnapshot(4, 4, 1, 2);
        assertThat(count("SELECT COUNT(*) FROM metric_session WHERE state='ACTIVE'")).isEqualTo(4);
        assertThat(count("SELECT COUNT(*) FROM metric_bootstrap b JOIN metric_session s USING (session_ref) WHERE s.state='ACTIVE'")).isZero();
        assertThat(sql.queryForList("""
                SELECT CONCAT(business_date, '/', hour, '=', session_count)
                FROM metric_session_hourly ORDER BY business_date, hour
                """, String.class)).containsExactly("2026-11-17/23=1", "2026-11-18/0=2", "2026-11-18/1=1");
        assertThat(sql.queryForList("""
                SELECT CONCAT(business_date, '=', session_count) FROM metric_product_daily
                WHERE product_id=9951 ORDER BY business_date
                """, String.class)).containsExactly("2026-11-17=1", "2026-11-18=3");
        assertThat(count("SELECT COUNT(*) FROM metric_product_daily WHERE product_id NOT IN (9951,9952)")).isZero();
        assertThat(count("SELECT COUNT(*) FROM metric_search_daily WHERE business_date='2026-11-18'")).isZero();
        assertThat(firstCapture())
                .isEqualTo(captureStartedAt.get())
                .isBetween(MetricsRepository.utc(START), MetricsRepository.utc(START.plusSeconds(45)));
        assertThat(metrics.operationalCounts()).containsKeys("duplicates", "failures");
        assertThat(metrics.operationalCounts().get("duplicates")).isGreaterThanOrEqualTo(3);
        assertThat(metrics.operationalCounts().get("failures")).isGreaterThanOrEqualTo(1);
        assertThat(sql.queryForObject("""
                SELECT name FROM metric_catalog_dimension
                WHERE entity_type='SUBCATEGORY' AND entity_id=9952 AND deleted=TRUE
                """, String.class)).isEqualTo("Cemento blanco T5");
    }

    private String checkpoint(String action, String ref) {
        switch (action) {
            case "time" -> { }
            case "start" -> setClock(START);
            case "one" -> {
                assertThat(count("SELECT SUM(session_count) FROM metric_session_hourly")).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM metric_session WHERE state='ACTIVE'")).isEqualTo(1);
                captureStartedAt.set(firstCapture());
            }
            case "after-a" -> assertSnapshot(1, 1, 0, 1);
            case "midnight" -> setClock(AFTER_MIDNIGHT);
            case "two" -> assertSnapshot(2, 2, 1, 2);
            case "after-inactivity" -> {
                var last = sql.queryForObject("SELECT last_activity_at FROM metric_session WHERE session_ref=?",
                        LocalDateTime.class, ref);
                setClock(last.toInstant(ZoneOffset.UTC).plusSeconds(30 * 60 + 2));
            }
            case "three" -> assertSnapshot(3, 3, 1, 2);
            case "staff" -> setClock(STAFF_START);
            case "four" -> assertSnapshot(4, 4, 1, 2);
            case "capture-off" -> sql.update("UPDATE metric_capture_state SET enabled=FALSE WHERE id=1");
            case "capture-on" -> sql.update("UPDATE metric_capture_state SET enabled=TRUE WHERE id=1");
            case "write-fails" -> sql.execute("RENAME TABLE metric_event_receipt TO metric_event_receipt_t5");
            case "restore-write" -> sql.execute("RENAME TABLE metric_event_receipt_t5 TO metric_event_receipt");
            case "delete-leaf" -> subcategories.delete(SECOND_LEVEL);
            default -> throw new IllegalArgumentException("Unknown T5 checkpoint: " + action);
        }
        return clock.get().instant().toString();
    }

    private void setClock(Instant time) {
        var system = Clock.systemUTC();
        clock.set(Clock.offset(system, Duration.between(system.instant(), time)));
    }

    private LocalDateTime firstCapture() {
        return sql.queryForObject("SELECT first_capture_at FROM metric_capture_state WHERE id=1", LocalDateTime.class);
    }

    private void assertSnapshot(long sessions, long p1, long p2, long categoryVisits) {
        assertThat(count("SELECT SUM(session_count) FROM metric_session_hourly")).as("session starts").isEqualTo(sessions);
        assertThat(count("SELECT SUM(session_count) FROM metric_product_daily WHERE product_id=9951")).as("P1").isEqualTo(p1);
        assertThat(count("SELECT COALESCE(SUM(session_count),0) FROM metric_product_daily WHERE product_id=9952")).as("P2").isEqualTo(p2);
        assertThat(count("SELECT SUM(session_count) FROM metric_category_daily")).as("total category visits").isEqualTo(categoryVisits + 2);
        assertThat(count("SELECT SUM(session_count) FROM metric_category_daily WHERE node_id=9950")).as("C").isEqualTo(categoryVisits);
        assertThat(count("SELECT SUM(session_count) FROM metric_category_daily WHERE node_id=9951")).as("S1").isEqualTo(1);
        assertThat(count("SELECT SUM(session_count) FROM metric_category_daily WHERE node_id=9952")).as("S2").isEqualTo(1);
        assertThat(count("SELECT SUM(search_count) FROM metric_search_daily")).as("searches").isEqualTo(3);
        assertThat(count("SELECT SUM(empty_count) FROM metric_search_daily")).as("empty searches").isEqualTo(1);
        assertThat(count("SELECT SUM(search_count) FROM metric_search_daily WHERE normalized_term='cemento'")).isEqualTo(2);
        assertThat(count("SELECT SUM(empty_count) FROM metric_search_daily WHERE normalized_term='cemento'")).isZero();
        assertThat(count("SELECT SUM(empty_count) FROM metric_search_daily WHERE normalized_term='" + EMPTY_TERM + "'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM metric_event_receipt WHERE type='SEARCH'")).isEqualTo(3);
    }

    private static String accessToken(User user, String ref, Instant expires, byte[] key) {
        return Jwts.builder().setSubject(user.getId().toString()).claim("sid", ref)
                .setExpiration(Date.from(expires)).signWith(Keys.hmacShaKeyFor(key)).compact();
    }

    private void runBrowser(String script, Path tmp, Map<String, String> environment) throws Exception {
        var frontend = Path.of("../../Frontend/react-starter").toAbsolutePath().normalize();
        var browserLog = tmp.resolve("browser.log");
        var command = new ProcessBuilder("node", "e2e/" + script)
                .directory(frontend.toFile())
                .redirectErrorStream(true)
                .redirectOutput(browserLog.toFile());
        command.environment().put("METRICS_TEST_API", "http://127.0.0.1:" + port);
        command.environment().putAll(environment);
        Process browser = command.start();
        boolean completed;
        try {
            completed = browser.waitFor(180, TimeUnit.SECONDS);
        } finally {
            if (browser.isAlive()) {
                browser.descendants().forEach(ProcessHandle::destroyForcibly);
                browser.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            }
        }
        String browserOutput = Files.readString(browserLog);
        assertThat(completed).as("browser suite finished%n%s", browserOutput).isTrue();
        assertThat(browser.exitValue()).as("browser assertions passed%n%s", browserOutput).isZero();
        System.out.println(browserOutput);
    }

    private long count(String query) {
        return sql.queryForObject(query, Long.class);
    }

    private void seed() {
        sql.update("""
                INSERT INTO categories(id,nombre,nombre_normalizado,icono,activo,created_at,updated_at)
                VALUES(9901,'Materiales T2','materiales-t2','brick',TRUE,NOW(),NOW())
                """);
        sql.update("""
                INSERT INTO subcategories(id,category_id,nombre,nombre_normalizado,parent_subcategory_id,created_at,updated_at)
                VALUES(9902,9901,'Cementos T2','cementos-t2',NULL,NOW(),NOW())
                """);
        sql.update("""
                INSERT INTO subcategories(id,category_id,nombre,nombre_normalizado,parent_subcategory_id,created_at,updated_at)
                VALUES(9903,9901,'Blanco T2','blanco-t2',9902,NOW(),NOW()),(9904,9901,'Gris T2','gris-t2',9902,NOW(),NOW())
                """);
        sql.update("""
                INSERT INTO products(id,category_id,nombre,activo,destacado,created_at,updated_at)
                VALUES(9901,9901,'Cemento T2',TRUE,FALSE,NOW(),NOW())
                """);
        sql.update("""
                INSERT INTO product_variants(id,product_id,sku,precio_referencia,disponible,activo,created_at,updated_at)
                VALUES(9901,9901,'T2-1',100,TRUE,TRUE,NOW(),NOW()),(9902,9901,'T2-2',110,TRUE,TRUE,NOW(),NOW())
                """);
    }

    private void seedLifecycle() {
        sql.update("""
                INSERT INTO categories(id,nombre,nombre_normalizado,icono,activo,created_at,updated_at)
                VALUES(9950,'Construcción T5','construccion-t5','brick',TRUE,NOW(),NOW())
                """);
        sql.update("""
                INSERT INTO subcategories(id,category_id,nombre,nombre_normalizado,parent_subcategory_id,created_at,updated_at)
                VALUES(9951,9950,'Cementos T5','cementos-t5',NULL,NOW(),NOW())
                """);
        sql.update("""
                INSERT INTO subcategories(id,category_id,nombre,nombre_normalizado,parent_subcategory_id,created_at,updated_at)
                VALUES(9952,9950,'Cemento blanco T5','cemento-blanco-t5',9951,NOW(),NOW())
                """);
        product(P1, "Cemento gris T5", 9951, "T5-1");
        variant(P1, 9952, "T5-2");
        product(P2, "Cemento rápido T5", 9953, "T5-3");
        for (int index = 0; index < 21; index++) {
            product(9960 + index, "Paginacion T5 " + index, 9960 + index, "T5-page-" + index);
        }
    }

    private void product(long id, String name, long variantId, String sku) {
        sql.update("""
                INSERT INTO products(id,category_id,nombre,activo,destacado,created_at,updated_at)
                VALUES(?,?,?,TRUE,FALSE,NOW(),NOW())
                """, id, ROOT, name);
        variant(id, variantId, sku);
    }

    private void variant(long productId, long id, String sku) {
        sql.update("""
                INSERT INTO product_variants(id,product_id,sku,precio_referencia,disponible,activo,created_at,updated_at)
                VALUES(?,?,?,100,TRUE,TRUE,NOW(),NOW())
                """, id, productId, sku);
    }
}
