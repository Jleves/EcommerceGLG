package com.ashenox.starter.metrics.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import jakarta.annotation.PreDestroy;

/** Owns the private pool without exposing another DataSource bean to JPA/Flyway autoconfiguration. */
@Component
public class MetricsDatabase {
    private final Environment environment;
    private HikariDataSource pool;
    private JdbcTemplate jdbc;
    private TransactionTemplate transaction;
    public MetricsDatabase(Environment environment) { this.environment = environment; }
    private synchronized void initialize() {
        if (pool != null) return;
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(environment.getRequiredProperty("spring.datasource.url"));
        config.setUsername(environment.getProperty("spring.datasource.username", ""));
        config.setPassword(environment.getProperty("spring.datasource.password", ""));
        config.setMaximumPoolSize(2); config.setMinimumIdle(0);
        config.setConnectionTimeout(250); config.setValidationTimeout(250);
        config.setInitializationFailTimeout(-1); config.setPoolName("metrics-ingestion");
        if (config.getJdbcUrl().startsWith("jdbc:mysql:")) {
            config.addDataSourceProperty("connectionTimeZone", "UTC");
            config.addDataSourceProperty("forceConnectionTimeZoneToSession", "true");
            config.addDataSourceProperty("connectTimeout", "250");
            config.addDataSourceProperty("socketTimeout", "1000");
            config.setConnectionInitSql("SET SESSION innodb_lock_wait_timeout=1");
        }
        pool = new HikariDataSource(config);
        jdbc = new JdbcTemplate(pool); jdbc.setQueryTimeout(1);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(pool));
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        // Reads after waiting for the session lock must observe the preceding writer's receipts and quotas.
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(1);
    }
    public JdbcTemplate jdbc() { initialize(); return jdbc; }
    public TransactionTemplate transaction() { initialize(); return transaction; }
    @PreDestroy public synchronized void close() { if (pool != null) pool.close(); }
}
