CREATE TABLE search_outbox (
    id BIGINT NOT NULL AUTO_INCREMENT,
    frame_id BIGINT NOT NULL,
    frame_version BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    next_attempt_at DATETIME(6) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    failed_at DATETIME(6) NULL,
    last_error VARCHAR(64) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_search_outbox_frame_version (frame_id, frame_version),
    KEY ix_search_outbox_pending (failed_at, next_attempt_at, id)
) ENGINE=InnoDB;

CREATE TABLE search_index_generation (
    index_name VARCHAR(255) NOT NULL,
    retire_after DATETIME(6) NULL,
    PRIMARY KEY (index_name)
) ENGINE=InnoDB;
