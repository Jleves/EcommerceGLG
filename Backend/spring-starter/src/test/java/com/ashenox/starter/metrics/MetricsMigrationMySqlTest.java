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
        var flyway=Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).load();
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1); flyway.validate();
        try(var c=DriverManager.getConnection(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var s=c.createStatement()) {
            try(var rs=s.executeQuery("SELECT enabled,first_capture_at FROM metric_capture_state")) { assertThat(rs.next()).isTrue(); assertThat(rs.getBoolean(1)).isFalse(); assertThat(rs.getObject(2)).isNull(); }
            try(var rs=s.executeQuery("SELECT nombre FROM categories WHERE id=9901")) { assertThat(rs.next()).isTrue(); assertThat(rs.getString(1)).isEqualTo("Conservar"); }
            try(var rs=s.executeQuery("SHOW INDEX FROM metric_product_daily WHERE Key_name='idx_metric_product_date'")) { assertThat(rs.next()).isTrue(); }
        }
    }
}
