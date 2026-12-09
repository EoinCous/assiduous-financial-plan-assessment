ALTER TABLE documents
    ADD COLUMN lifecycle_status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE';

ALTER TABLE documents
    ADD COLUMN deletion_error_code VARCHAR(64);

ALTER TABLE documents
    ALTER COLUMN created_by_user_id DROP NOT NULL;

ALTER TABLE documents
    ADD CONSTRAINT ck_documents_lifecycle_status
        CHECK (lifecycle_status IN ('ACTIVE', 'DELETION_PENDING', 'DELETED'));

ALTER TABLE document_processing_jobs
    DROP CONSTRAINT ck_document_jobs_status;

ALTER TABLE document_processing_jobs
    ADD CONSTRAINT ck_document_jobs_status
        CHECK (status IN ('QUEUED', 'PROCESSING', 'RETRY_WAIT', 'COMPLETED', 'FAILED', 'CANCELLED'));

CREATE TABLE document_deletion_jobs (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_id UUID NOT NULL,
    status VARCHAR(24) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    cleanup_not_before TIMESTAMP WITH TIME ZONE NOT NULL,
    locked_by UUID,
    lock_expires_at TIMESTAMP WITH TIME ZONE,
    last_error_code VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_document_deletion_jobs_document_tenant
        FOREIGN KEY (document_id, organisation_id)
        REFERENCES documents (id, organisation_id),
    CONSTRAINT uq_document_deletion_jobs_document
        UNIQUE (organisation_id, document_id),
    CONSTRAINT ck_document_deletion_jobs_status
        CHECK (status IN ('QUEUED', 'PROCESSING', 'RETRY_WAIT', 'COMPLETED')),
    CONSTRAINT ck_document_deletion_jobs_attempts
        CHECK (attempt_count >= 0),
    CONSTRAINT ck_document_deletion_jobs_lease
        CHECK (
            (status = 'PROCESSING' AND locked_by IS NOT NULL AND lock_expires_at IS NOT NULL)
            OR (status <> 'PROCESSING' AND locked_by IS NULL AND lock_expires_at IS NULL)
        )
);

CREATE INDEX idx_document_deletion_jobs_claim
    ON document_deletion_jobs (status, next_attempt_at, cleanup_not_before, created_at);
