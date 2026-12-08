CREATE TABLE documents (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    workflow_id UUID,
    display_name VARCHAR(255) NOT NULL,
    created_by_user_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_documents_organisation
        FOREIGN KEY (organisation_id) REFERENCES organisations (id),
    CONSTRAINT uq_documents_id_organisation UNIQUE (id, organisation_id),
    CONSTRAINT fk_documents_workflow_organisation
        FOREIGN KEY (workflow_id, organisation_id)
        REFERENCES workflows (id, organisation_id),
    CONSTRAINT ck_documents_display_name_not_blank
        CHECK (length(btrim(display_name)) > 0)
);

CREATE INDEX idx_documents_organisation_updated
    ON documents (organisation_id, updated_at DESC);
CREATE INDEX idx_documents_organisation_workflow_updated
    ON documents (organisation_id, workflow_id, updated_at DESC);

CREATE TABLE document_versions (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_id UUID NOT NULL,
    version_number INTEGER NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    declared_mime_type VARCHAR(127) NOT NULL,
    detected_mime_type VARCHAR(127),
    file_size_bytes BIGINT NOT NULL,
    sha256 VARCHAR(64),
    duplicate_of_version_id UUID,
    storage_bucket VARCHAR(100) NOT NULL,
    storage_object_key VARCHAR(512) NOT NULL,
    uploaded_by_user_id UUID NOT NULL,
    idempotency_key VARCHAR(128),
    processing_status VARCHAR(32) NOT NULL,
    failure_reason VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_document_versions_document_organisation
        FOREIGN KEY (document_id, organisation_id)
        REFERENCES documents (id, organisation_id),
    CONSTRAINT uq_document_versions_id_organisation
        UNIQUE (id, organisation_id),
    CONSTRAINT fk_document_versions_duplicate_organisation
        FOREIGN KEY (duplicate_of_version_id, organisation_id)
        REFERENCES document_versions (id, organisation_id),
    CONSTRAINT uq_document_versions_document_number
        UNIQUE (organisation_id, document_id, version_number),
    CONSTRAINT uq_document_versions_storage_key UNIQUE (storage_bucket, storage_object_key),
    CONSTRAINT uq_document_versions_idempotency
        UNIQUE (organisation_id, idempotency_key),
    CONSTRAINT ck_document_versions_number_positive CHECK (version_number > 0),
    CONSTRAINT ck_document_versions_file_size_positive CHECK (file_size_bytes > 0),
    CONSTRAINT ck_document_versions_sha256
        CHECK (sha256 IS NULL OR length(sha256) = 64),
    CONSTRAINT ck_document_versions_bucket CHECK (storage_bucket = 'company-documents'),
    CONSTRAINT ck_document_versions_object_key
        CHECK (storage_object_key LIKE 'organisations/%/documents/%/versions/%/%'),
    CONSTRAINT ck_document_versions_status
        CHECK (processing_status IN (
            'PENDING_UPLOAD',
            'QUEUED',
            'PROCESSING',
            'AWAITING_REVIEW',
            'COMPLETED',
            'DUPLICATE',
            'FAILED'
        ))
);

CREATE INDEX idx_document_versions_organisation_document
    ON document_versions (organisation_id, document_id, version_number DESC);
CREATE INDEX idx_document_versions_organisation_status_updated
    ON document_versions (organisation_id, processing_status, updated_at);

CREATE TABLE document_processing_jobs (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_version_id UUID NOT NULL,
    job_type VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_document_jobs_version_organisation
        FOREIGN KEY (document_version_id, organisation_id)
        REFERENCES document_versions (id, organisation_id),
    CONSTRAINT uq_document_jobs_version_type
        UNIQUE (organisation_id, document_version_id, job_type),
    CONSTRAINT ck_document_jobs_status CHECK (status IN ('QUEUED', 'PROCESSING', 'COMPLETED', 'FAILED')),
    CONSTRAINT ck_document_jobs_type CHECK (job_type = 'DOCUMENT_INGESTION')
);

CREATE INDEX idx_document_processing_jobs_organisation_status
    ON document_processing_jobs (organisation_id, status, created_at);
