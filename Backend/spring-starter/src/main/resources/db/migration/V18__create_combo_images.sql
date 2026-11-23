CREATE TABLE combo_images (
    id BIGINT NOT NULL AUTO_INCREMENT,
    combo_id BIGINT NOT NULL,
    position INT NOT NULL DEFAULT 0,
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    revision VARCHAR(36) NOT NULL,
    status VARCHAR(20) NOT NULL,
    primary_combo_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN status = 'PUBLISHED' AND is_primary = TRUE THEN combo_id ELSE NULL END
    ),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_combo_images_combo FOREIGN KEY (combo_id) REFERENCES combos (id),
    CONSTRAINT uq_combo_images_primary UNIQUE (primary_combo_id),
    CONSTRAINT ck_combo_images_state CHECK (
        (status = 'PENDING' AND position = 0 AND is_primary = FALSE)
        OR (status = 'PUBLISHED' AND position BETWEEN 1 AND 5)
    ),
    INDEX idx_combo_images_gallery (combo_id, status, position, id)
);

CREATE TABLE combo_image_storage_operations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    combo_id BIGINT NOT NULL,
    image_id BIGINT NOT NULL,
    revision VARCHAR(36) NOT NULL,
    thumbnail_key VARCHAR(500) NOT NULL,
    detail_key VARCHAR(500) NOT NULL,
    status VARCHAR(24) NOT NULL,
    uncertain_write BOOLEAN NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_execution_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_combo_image_storage_image UNIQUE (combo_id, image_id),
    CONSTRAINT ck_combo_image_storage_status CHECK (
        status IN ('PENDING_UPLOAD', 'UPLOADED', 'PUBLISHED', 'CLEANUP_REQUIRED', 'RECHECK_UPLOAD', 'COMPLETE')
    ),
    INDEX idx_combo_image_storage_due (status, next_execution_at, id)
);
