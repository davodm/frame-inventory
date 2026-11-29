CREATE SEQUENCE frame_business_id_seq
    START WITH 3000000000
    INCREMENT BY 1;

CREATE TABLE format_definition (
    format_code VARCHAR(32) NOT NULL,
    size_group_code VARCHAR(8) NOT NULL,
    PRIMARY KEY (format_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE frame (
    id BIGINT NOT NULL AUTO_INCREMENT,
    frame_id BIGINT NOT NULL,
    description VARCHAR(500) NULL,
    status VARCHAR(32) NOT NULL,
    status_reason VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_frame_frame_id UNIQUE (frame_id),
    CONSTRAINT chk_frame_status CHECK (
        status IN ('DRAFT', 'LIVE', 'PENDING', 'MAINTENANCE', 'BLOCKED')
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE frame_location (
    frame_pk BIGINT NOT NULL,
    site_no VARCHAR(32) NULL,
    inventory_site_no BIGINT NULL,
    site_name VARCHAR(128) NULL,
    address VARCHAR(255) NULL,
    region VARCHAR(64) NULL,
    country_code CHAR(2) NULL,
    town VARCHAR(128) NULL,
    postcode VARCHAR(16) NULL,
    coordinates POINT NULL,
    environment VARCHAR(32) NULL,
    distance_to_closest_school INT UNSIGNED NULL,
    panel_number VARCHAR(4) NULL,
    PRIMARY KEY (frame_pk),
    CONSTRAINT fk_frame_location_frame FOREIGN KEY (frame_pk)
        REFERENCES frame (id) ON DELETE CASCADE,
    CONSTRAINT chk_frame_location_environment CHECK (
        environment IS NULL
        OR environment IN ('ROADSIDE', 'UNDERGROUND', 'RAIL', 'AIRPORT')
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE frame_format (
    frame_pk BIGINT NOT NULL,
    format_code VARCHAR(32) NULL,
    display_type VARCHAR(16) NULL,
    illumination_type_id TINYINT UNSIGNED NULL,
    number_of_slots SMALLINT UNSIGNED NULL,
    size_code VARCHAR(16) NULL,
    aspect_ratio_code VARCHAR(64) NULL,
    pixel_height INT UNSIGNED NULL,
    pixel_width INT UNSIGNED NULL,
    size_class VARCHAR(32) NULL,
    PRIMARY KEY (frame_pk),
    CONSTRAINT fk_frame_format_frame FOREIGN KEY (frame_pk)
        REFERENCES frame (id) ON DELETE CASCADE,
    CONSTRAINT fk_frame_format_definition FOREIGN KEY (format_code)
        REFERENCES format_definition (format_code),
    CONSTRAINT chk_frame_format_display_type CHECK (
        display_type IS NULL OR display_type IN ('CLASSIC', 'DIGITAL')
    ),
    CONSTRAINT chk_frame_format_illumination CHECK (
        illumination_type_id IS NULL OR illumination_type_id IN (1, 2, 3)
    ),
    CONSTRAINT chk_frame_format_size_class CHECK (
        size_class IS NULL
        OR size_class IN ('SMALL', 'MEDIUM', 'LARGE', 'EXTRA_LARGE')
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE frame_commercial (
    frame_pk BIGINT NOT NULL,
    impact_weight DECIMAL(12, 4) NULL,
    production_rate_card DECIMAL(12, 2) NULL,
    pricing_grade VARCHAR(32) NULL,
    premium BOOLEAN NULL,
    PRIMARY KEY (frame_pk),
    CONSTRAINT fk_frame_commercial_frame FOREIGN KEY (frame_pk)
        REFERENCES frame (id) ON DELETE CASCADE,
    CONSTRAINT chk_frame_commercial_pricing_grade CHECK (
        pricing_grade IS NULL OR pricing_grade IN ('CORE', 'PREMIUM', 'PLATINUM')
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE frame_external_reference (
    id BIGINT NOT NULL AUTO_INCREMENT,
    frame_pk BIGINT NOT NULL,
    external_system VARCHAR(32) NOT NULL,
    reference_type VARCHAR(32) NOT NULL,
    reference_value VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_frame_external_reference_frame FOREIGN KEY (frame_pk)
        REFERENCES frame (id) ON DELETE CASCADE,
    CONSTRAINT uk_frame_external_reference_kind UNIQUE (
        frame_pk, external_system, reference_type
    ),
    CONSTRAINT chk_frame_external_reference_kind CHECK (
        (external_system = 'PRICING' AND reference_type = 'PRICE_ENTITY')
        OR (
            external_system = 'BROADSIGN'
            AND reference_type IN ('DISPLAY_UNIT', 'FRAME', 'DOMAIN')
        )
    ),
    INDEX idx_frame_external_reference_lookup (
        external_system, reference_type, reference_value
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE frame_link (
    lower_frame_pk BIGINT NOT NULL,
    upper_frame_pk BIGINT NOT NULL,
    PRIMARY KEY (lower_frame_pk, upper_frame_pk),
    CONSTRAINT fk_frame_link_lower FOREIGN KEY (lower_frame_pk)
        REFERENCES frame (id) ON DELETE CASCADE,
    CONSTRAINT fk_frame_link_upper FOREIGN KEY (upper_frame_pk)
        REFERENCES frame (id) ON DELETE CASCADE,
    CONSTRAINT chk_frame_link_order CHECK (lower_frame_pk < upper_frame_pk),
    INDEX idx_frame_link_upper (upper_frame_pk)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE import_job (
    id BIGINT NOT NULL AUTO_INCREMENT,
    file_name VARCHAR(255) NOT NULL,
    status VARCHAR(16) NOT NULL,
    requested_at DATETIME(6) NOT NULL,
    started_at DATETIME(6) NULL,
    completed_at DATETIME(6) NULL,
    total_rows INT UNSIGNED NOT NULL DEFAULT 0,
    succeeded_rows INT UNSIGNED NOT NULL DEFAULT 0,
    failed_rows INT UNSIGNED NOT NULL DEFAULT 0,
    summary VARCHAR(1000) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT chk_import_job_status CHECK (
        status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED')
    ),
    INDEX idx_import_job_status_requested (status, requested_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE frame_change (
    id BIGINT NOT NULL AUTO_INCREMENT,
    frame_pk BIGINT NOT NULL,
    frame_version BIGINT NOT NULL,
    change_type VARCHAR(16) NOT NULL,
    change_source VARCHAR(16) NOT NULL,
    actor VARCHAR(128) NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    import_job_id BIGINT NULL,
    field_changes JSON NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_frame_change_frame FOREIGN KEY (frame_pk)
        REFERENCES frame (id),
    CONSTRAINT fk_frame_change_import_job FOREIGN KEY (import_job_id)
        REFERENCES import_job (id) ON DELETE SET NULL,
    CONSTRAINT uk_frame_change_version UNIQUE (frame_pk, frame_version),
    CONSTRAINT chk_frame_change_type CHECK (
        change_type IN ('CREATED', 'UPDATED')
    ),
    CONSTRAINT chk_frame_change_source CHECK (
        change_source IN ('UI', 'CSV_IMPORT')
    ),
    INDEX idx_frame_change_history (frame_pk, changed_at DESC, id DESC)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
