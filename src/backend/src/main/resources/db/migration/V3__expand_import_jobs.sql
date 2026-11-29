ALTER TABLE import_job
    DROP CONSTRAINT chk_import_job_status;

ALTER TABLE import_job
    MODIFY status VARCHAR(32) NOT NULL,
    ADD COLUMN actor VARCHAR(128) NULL AFTER file_name,
    ADD COLUMN created_rows INT UNSIGNED NOT NULL DEFAULT 0 AFTER total_rows,
    ADD COLUMN updated_rows INT UNSIGNED NOT NULL DEFAULT 0 AFTER created_rows,
    ADD COLUMN unchanged_rows INT UNSIGNED NOT NULL DEFAULT 0 AFTER updated_rows,
    ADD COLUMN invalid_rows INT UNSIGNED NOT NULL DEFAULT 0 AFTER unchanged_rows,
    ADD COLUMN warning_count INT UNSIGNED NOT NULL DEFAULT 0 AFTER invalid_rows,
    ADD COLUMN issues JSON NULL AFTER summary,
    ADD COLUMN issues_truncated BOOLEAN NOT NULL DEFAULT FALSE AFTER issues;

UPDATE import_job
SET actor = 'legacy-import', issues = JSON_ARRAY();

ALTER TABLE import_job
    MODIFY actor VARCHAR(128) NOT NULL,
    MODIFY issues JSON NOT NULL,
    DROP COLUMN succeeded_rows,
    DROP COLUMN failed_rows,
    ADD CONSTRAINT chk_import_job_status CHECK (
        status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'COMPLETED_WITH_ERRORS', 'FAILED')
    );
