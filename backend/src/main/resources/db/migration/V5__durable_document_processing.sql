ALTER TABLE document_versions
    ADD CONSTRAINT uq_document_versions_id_document_organisation
        UNIQUE (id, document_id, organisation_id);

ALTER TABLE document_versions
    DROP CONSTRAINT ck_document_versions_status;

UPDATE document_versions
SET processing_status = CASE processing_status
    WHEN 'PENDING_UPLOAD' THEN 'UPLOAD_PENDING'
    WHEN 'AWAITING_REVIEW' THEN 'REVIEW_REQUIRED'
    WHEN 'PROCESSING' THEN 'QUEUED'
    ELSE processing_status
END;

ALTER TABLE document_versions
    ADD CONSTRAINT ck_document_versions_status
        CHECK (processing_status IN (
            'UPLOAD_PENDING',
            'UPLOADED',
            'QUEUED',
            'PROCESSING',
            'REVIEW_REQUIRED',
            'COMPLETED',
            'DUPLICATE',
            'FAILED',
            'UNSUPPORTED',
            'OCR_REQUIRED'
        ));

ALTER TABLE document_versions
    ADD COLUMN last_error_code VARCHAR(64);

ALTER TABLE document_processing_jobs
    ADD COLUMN document_id UUID;
ALTER TABLE document_processing_jobs
    ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_processing_jobs
    ADD COLUMN max_attempts INTEGER NOT NULL DEFAULT 4;
ALTER TABLE document_processing_jobs
    ADD COLUMN next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE document_processing_jobs
    ADD COLUMN locked_by UUID;
ALTER TABLE document_processing_jobs
    ADD COLUMN lock_expires_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE document_processing_jobs
    ADD COLUMN last_error_code VARCHAR(64);
ALTER TABLE document_processing_jobs
    ADD COLUMN started_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE document_processing_jobs
    ADD COLUMN completed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE document_processing_jobs
    ADD COLUMN updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

UPDATE document_processing_jobs j
SET document_id = (
    SELECT v.document_id
    FROM document_versions v
    WHERE v.id = j.document_version_id
      AND v.organisation_id = j.organisation_id
);

UPDATE document_processing_jobs
SET status = 'QUEUED'
WHERE status = 'PROCESSING';

ALTER TABLE document_processing_jobs
    ALTER COLUMN document_id SET NOT NULL;

ALTER TABLE document_processing_jobs
    ADD CONSTRAINT fk_document_jobs_version_document_tenant
        FOREIGN KEY (document_version_id, document_id, organisation_id)
        REFERENCES document_versions (id, document_id, organisation_id);

ALTER TABLE document_processing_jobs
    ADD CONSTRAINT ck_document_jobs_attempts
        CHECK (attempt_count >= 0 AND max_attempts > 0 AND attempt_count <= max_attempts);

ALTER TABLE document_processing_jobs
    ADD CONSTRAINT ck_document_jobs_lease
        CHECK (
            (status = 'PROCESSING' AND locked_by IS NOT NULL AND lock_expires_at IS NOT NULL)
            OR (status <> 'PROCESSING' AND locked_by IS NULL AND lock_expires_at IS NULL)
        );

ALTER TABLE document_processing_jobs
    DROP CONSTRAINT ck_document_jobs_status;

ALTER TABLE document_processing_jobs
    ADD CONSTRAINT ck_document_jobs_status
        CHECK (status IN ('QUEUED', 'PROCESSING', 'RETRY_WAIT', 'COMPLETED', 'FAILED'));

CREATE INDEX idx_document_jobs_claim
    ON document_processing_jobs (status, next_attempt_at, created_at);
CREATE INDEX idx_document_jobs_expired_lease
    ON document_processing_jobs (status, lock_expires_at);
