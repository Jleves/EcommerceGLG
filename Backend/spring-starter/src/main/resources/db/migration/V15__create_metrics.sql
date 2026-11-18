CREATE TABLE metric_session (
 session_ref CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 cookie_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 state VARCHAR(8) NOT NULL, started_at DATETIME(3) NOT NULL,
 last_activity_at DATETIME(3) NOT NULL, purge_after DATETIME(3) NOT NULL,
 predecessor CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
 INDEX idx_metric_session_purge (purge_after)
);
CREATE TABLE metric_bootstrap (
 bootstrap_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 session_ref CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 encrypted_secret VARBINARY(128) NOT NULL, nonce VARBINARY(12) NOT NULL,
 expires_at DATETIME(3) NOT NULL, INDEX idx_metric_bootstrap_expiry (expires_at)
);
CREATE TABLE metric_event_receipt (
 session_ref CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 type VARCHAR(20) NOT NULL, payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 accepted_at DATETIME(3) NOT NULL, purge_after DATETIME(3) NOT NULL,
 PRIMARY KEY(session_ref,event_id), INDEX idx_metric_receipt_purge(purge_after)
);
CREATE TABLE metric_entity_seen (
 session_ref CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 entity_type VARCHAR(16) NOT NULL, entity_id BIGINT NOT NULL, business_date DATE NOT NULL,
 category_id BIGINT NOT NULL DEFAULT 0, parent_subcategory_id BIGINT NOT NULL DEFAULT 0, level INT NOT NULL DEFAULT 0,
 PRIMARY KEY(session_ref,entity_type,entity_id)
);
CREATE TABLE metric_search_daily (
 business_date DATE NOT NULL, normalized_term VARCHAR(160) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
 search_count BIGINT NOT NULL, empty_count BIGINT NOT NULL,
 PRIMARY KEY(business_date,normalized_term), CHECK(search_count >= 0), CHECK(empty_count >= 0)
);
CREATE TABLE metric_product_daily (
 business_date DATE NOT NULL, product_id BIGINT NOT NULL, session_count BIGINT NOT NULL,
 PRIMARY KEY(business_date,product_id), INDEX idx_metric_product_date(product_id,business_date), CHECK(session_count >= 0)
);
CREATE TABLE metric_category_daily (
 business_date DATE NOT NULL, node_type VARCHAR(16) NOT NULL, node_id BIGINT NOT NULL,
 category_id BIGINT NOT NULL, parent_subcategory_id BIGINT NOT NULL, level INT NOT NULL,
 session_count BIGINT NOT NULL,
 PRIMARY KEY(business_date,node_type,node_id,category_id,parent_subcategory_id,level),
 INDEX idx_metric_category_date(category_id,parent_subcategory_id,business_date), CHECK(session_count >= 0)
);
CREATE TABLE metric_session_hourly (
 business_date DATE NOT NULL, `hour` INT NOT NULL, session_count BIGINT NOT NULL,
 PRIMARY KEY(business_date,`hour`), CHECK(`hour` BETWEEN 0 AND 23), CHECK(session_count >= 0)
);
CREATE TABLE metric_catalog_dimension (
 entity_type VARCHAR(16) NOT NULL, entity_id BIGINT NOT NULL, name VARCHAR(255) NOT NULL, deleted BOOLEAN NOT NULL DEFAULT FALSE,
 PRIMARY KEY(entity_type,entity_id)
);
CREATE TABLE metric_capture_state (
 id INT PRIMARY KEY, first_capture_at DATETIME(3) NULL, enabled BOOLEAN NOT NULL DEFAULT FALSE, CHECK(id=1)
);
INSERT INTO metric_capture_state(id,enabled) VALUES(1,FALSE);
CREATE TABLE metric_rate_window (
 session_ref CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 minute_start DATETIME(3) NOT NULL, bucket VARCHAR(8) NOT NULL, quantity BIGINT NOT NULL,
 expires_at DATETIME(3) NOT NULL, PRIMARY KEY(session_ref,minute_start,bucket),
 INDEX idx_metric_rate_expiry(expires_at), CHECK(quantity >= 0)
);
