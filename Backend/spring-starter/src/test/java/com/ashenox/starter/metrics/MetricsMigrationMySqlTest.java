package com.ashenox.starter.metrics;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.sql.DriverManager;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
class MetricsMigrationMySqlTest {
    @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4");
    @Test void upgradesV14WithoutEnablingCaptureOrChangingCatalog() throws Exception {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).target("14").load().migrate();
        try(var c=DriverManager.getConnection(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var s=c.createStatement()) {
            s.executeUpdate("INSERT INTO categories(id,nombre,nombre_normalizado,icono,created_at,updated_at) VALUES(9901,'Conservar','conservar','brick',NOW(),NOW())");
        }
        var v15=Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).target("15").load();
        assertThat(v15.migrate().migrationsExecuted).isEqualTo(1);
        try(var c=DriverManager.getConnection(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var s=c.createStatement()) {
            try(var rs=s.executeQuery("SELECT enabled,first_capture_at FROM metric_capture_state")) { assertThat(rs.next()).isTrue(); assertThat(rs.getBoolean(1)).isFalse(); assertThat(rs.getObject(2)).isNull(); }
            try(var rs=s.executeQuery("SELECT nombre FROM categories WHERE id=9901")) { assertThat(rs.next()).isTrue(); assertThat(rs.getString(1)).isEqualTo("Conservar"); }
            try(var rs=s.executeQuery("SHOW INDEX FROM metric_product_daily WHERE Key_name='idx_metric_product_date'")) { assertThat(rs.next()).isTrue(); }
            s.executeUpdate("UPDATE metric_capture_state SET first_capture_at='2026-11-18 03:00:00' WHERE id=1");
            s.executeUpdate("INSERT INTO metric_search_daily VALUES('2026-11-18','cemento',3,1)");
            s.executeUpdate("INSERT INTO metric_catalog_dimension VALUES('CATEGORY',9901,'Conservar',TRUE)");
        }

        var v16=Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).target("16").load();
        assertThat(v16.migrate().migrationsExecuted).isEqualTo(1);
        var latest=Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).load();
        latest.migrate();
        latest.validate();
        try(var c=DriverManager.getConnection(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var s=c.createStatement()) {
            try(var rs=s.executeQuery("SELECT enabled,DATE(first_capture_at) FROM metric_capture_state")) { assertThat(rs.next()).isTrue(); assertThat(rs.getBoolean(1)).isFalse(); assertThat(rs.getString(2)).isEqualTo("2026-11-18"); }
            try(var rs=s.executeQuery("SELECT search_count,empty_count FROM metric_search_daily WHERE normalized_term='cemento'")) { assertThat(rs.next()).isTrue(); assertThat(rs.getLong(1)).isEqualTo(3); assertThat(rs.getLong(2)).isEqualTo(1); }
            try(var rs=s.executeQuery("SELECT name,deleted FROM metric_catalog_dimension WHERE entity_type='CATEGORY' AND entity_id=9901")) { assertThat(rs.next()).isTrue(); assertThat(rs.getString(1)).isEqualTo("Conservar"); assertThat(rs.getBoolean(2)).isTrue(); }
            try(var rs=s.executeQuery("SHOW INDEX FROM metric_bootstrap WHERE Key_name='idx_metric_bootstrap_session'")) { assertThat(rs.next()).isTrue(); }
        }
    }
}
