CREATE TABLE combos (
    id BIGINT NOT NULL AUTO_INCREMENT,
    nombre VARCHAR(160) NOT NULL,
    descripcion VARCHAR(1000) NOT NULL,
    precio_referencia DECIMAL(15,2) NOT NULL,
    estado VARCHAR(9) NOT NULL DEFAULT 'DRAFT',
    last_published_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_combos_precio_positive CHECK (precio_referencia > 0),
    CONSTRAINT ck_combos_estado CHECK (estado IN ('DRAFT', 'PUBLISHED', 'PAUSED')),
    INDEX idx_combos_publication (estado, last_published_at, id)
);

CREATE TABLE combo_skus (
    combo_id BIGINT NOT NULL,
    position INT NOT NULL,
    sku VARCHAR(160) NOT NULL,
    sku_normalizado VARCHAR(320) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    PRIMARY KEY (combo_id, position),
    CONSTRAINT fk_combo_skus_combo FOREIGN KEY (combo_id) REFERENCES combos (id) ON DELETE CASCADE,
    CONSTRAINT uk_combo_skus_normalized UNIQUE (combo_id, sku_normalizado),
    CONSTRAINT ck_combo_skus_position CHECK (position BETWEEN 0 AND 4)
);
