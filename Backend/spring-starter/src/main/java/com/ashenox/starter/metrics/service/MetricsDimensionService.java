package com.ashenox.starter.metrics.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class MetricsDimensionService {
    public enum EntityType { PRODUCT, CATEGORY, SUBCATEGORY }

    private final JdbcTemplate jdbc;

    public MetricsDimensionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void syncName(EntityType type, long id, String name) {
        jdbc.update("UPDATE metric_catalog_dimension SET name=? WHERE entity_type=? AND entity_id=?",
                name, type.name(), id);
    }

    public void snapshotBeforeDelete(EntityType type, long id, String name) {
        jdbc.update("UPDATE metric_catalog_dimension SET name=?,deleted=TRUE WHERE entity_type=? AND entity_id=?",
                name, type.name(), id);
    }
}
