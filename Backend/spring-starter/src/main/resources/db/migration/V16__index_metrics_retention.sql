CREATE INDEX idx_metric_bootstrap_session ON metric_bootstrap (session_ref);
CREATE INDEX idx_metric_session_predecessor ON metric_session (predecessor);
CREATE INDEX idx_metric_seen_entity ON metric_entity_seen (entity_type, entity_id);
CREATE INDEX idx_metric_seen_category ON metric_entity_seen (category_id);
CREATE INDEX idx_metric_seen_parent ON metric_entity_seen (parent_subcategory_id);
CREATE INDEX idx_metric_category_node ON metric_category_daily (node_type, node_id);
CREATE INDEX idx_metric_category_parent ON metric_category_daily (parent_subcategory_id);
