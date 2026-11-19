package com.ashenox.starter.metrics;

import com.ashenox.starter.user.model.Role;
import com.ashenox.starter.user.model.User;
import com.ashenox.starter.user.repository.UserRepository;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Opt-in verification of React, browser cookies, Spring HTTP and disposable MySQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "metrics.enabled=true",
        "metrics.bootstrap-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver"
})
@ActiveProfiles("test")
@DirtiesContext
@Testcontainers
class MetricsBrowserIT {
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

    @Test
    void recordsOnlyConfirmedBrowserInteractions(@TempDir Path tmp) throws Exception {
        seed();
        var frontend = Path.of("../../Frontend/react-starter").toAbsolutePath().normalize();
        var browserLog = tmp.resolve("browser.log");
        var command = new ProcessBuilder("node", "e2e/metrics-interactions.mjs")
                .directory(frontend.toFile())
                .redirectErrorStream(true)
                .redirectOutput(browserLog.toFile());
        command.environment().put("METRICS_TEST_API", "http://localhost:" + port);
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

    private long count(String query) {
        return sql.queryForObject(query, Long.class);
    }

    private void seed() {
        sql.update("UPDATE metric_capture_state SET enabled=TRUE WHERE id=1");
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
        for (Role role : Role.values()) {
            users.saveAndFlush(User.builder()
                    .email(role.name().toLowerCase(Locale.ROOT) + "@example.com")
                    .passwordHash(passwords.encode("metrics-browser-test-password"))
                    .role(role)
                    .enabled(true)
                    .build());
        }
    }
}
