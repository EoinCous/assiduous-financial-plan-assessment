CREATE TABLE fact_extraction_runs (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_id UUID NOT NULL,
    document_version_id UUID NOT NULL,
    parse_run_id UUID NOT NULL,
    provider VARCHAR(64) NOT NULL,
    model VARCHAR(128),
    schema_version VARCHAR(32) NOT NULL,
    pipeline_version VARCHAR(64) NOT NULL,
    status VARCHAR(24) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_fact_extraction_runs_parse_tenant
        FOREIGN KEY (parse_run_id, document_version_id, organisation_id)
        REFERENCES document_parse_runs (id, document_version_id, organisation_id),
    CONSTRAINT fk_fact_extraction_runs_version_tenant
        FOREIGN KEY (document_version_id, document_id, organisation_id)
        REFERENCES document_versions (id, document_id, organisation_id),
    CONSTRAINT uq_fact_extraction_runs_id_version_tenant
        UNIQUE (id, document_version_id, organisation_id),
    CONSTRAINT ck_fact_extraction_runs_status
        CHECK (status IN ('COMPLETED', 'FAILED', 'VALIDATION_FAILED'))
);

CREATE TABLE extracted_facts (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_id UUID NOT NULL,
    document_version_id UUID NOT NULL,
    extraction_run_id UUID NOT NULL,
    source_fragment_id UUID NOT NULL,
    fact_name VARCHAR(128) NOT NULL,
    value_type VARCHAR(16) NOT NULL,
    original_value TEXT NOT NULL,
    current_value TEXT,
    currency VARCHAR(3),
    unit VARCHAR(64),
    scale VARCHAR(32),
    period_start DATE,
    period_end DATE,
    period_label VARCHAR(128),
    entity_scope VARCHAR(255),
    evidence_quote TEXT NOT NULL,
    confidence NUMERIC(7, 6),
    extraction_method VARCHAR(64) NOT NULL,
    pipeline_version VARCHAR(64) NOT NULL,
    review_status VARCHAR(24) NOT NULL,
    reviewed_by_user_id UUID,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_facts_extraction_run_tenant
        FOREIGN KEY (extraction_run_id, document_version_id, organisation_id)
        REFERENCES fact_extraction_runs (id, document_version_id, organisation_id),
    CONSTRAINT fk_facts_source_fragment_tenant
        FOREIGN KEY (source_fragment_id, document_version_id, organisation_id)
        REFERENCES document_source_fragments (id, document_version_id, organisation_id),
    CONSTRAINT fk_facts_version_tenant
        FOREIGN KEY (document_version_id, document_id, organisation_id)
        REFERENCES document_versions (id, document_id, organisation_id),
    CONSTRAINT ck_facts_value_type
        CHECK (value_type IN ('NUMBER', 'STRING', 'BOOLEAN')),
    CONSTRAINT ck_facts_review_status
        CHECK (review_status IN ('PENDING_REVIEW', 'ACCEPTED', 'CORRECTED', 'REJECTED')),
    CONSTRAINT ck_facts_confidence
        CHECK (confidence IS NULL OR (confidence >= 0 AND confidence <= 1)),
    CONSTRAINT ck_facts_period
        CHECK (period_start IS NULL OR period_end IS NULL OR period_start <= period_end),
    CONSTRAINT uq_extracted_facts_id_version_tenant
        UNIQUE (id, document_version_id, organisation_id)
);

CREATE INDEX idx_extracted_facts_version_review
    ON extracted_facts (organisation_id, document_version_id, review_status, created_at);
CREATE INDEX idx_extracted_facts_name_period
    ON extracted_facts (organisation_id, document_id, fact_name, period_start, period_end);

CREATE TABLE fact_extraction_validation_failures (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_version_id UUID NOT NULL,
    extraction_run_id UUID NOT NULL,
    candidate_index INTEGER NOT NULL,
    field_name VARCHAR(128),
    error_code VARCHAR(64) NOT NULL,
    safe_message VARCHAR(500) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_fact_validation_failures_run_tenant
        FOREIGN KEY (extraction_run_id, document_version_id, organisation_id)
        REFERENCES fact_extraction_runs (id, document_version_id, organisation_id),
    CONSTRAINT ck_fact_validation_failures_candidate CHECK (candidate_index >= 0)
);

CREATE TABLE fact_review_history (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_version_id UUID NOT NULL,
    fact_id UUID NOT NULL,
    reviewer_user_id UUID NOT NULL,
    reviewer_role VARCHAR(16) NOT NULL,
    action VARCHAR(16) NOT NULL,
    previous_value TEXT,
    new_value TEXT,
    reason VARCHAR(1000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_fact_review_history_fact_tenant
        FOREIGN KEY (fact_id, document_version_id, organisation_id)
        REFERENCES extracted_facts (id, document_version_id, organisation_id),
    CONSTRAINT ck_fact_review_history_action
        CHECK (action IN ('ACCEPT', 'CORRECT', 'REJECT')),
    CONSTRAINT ck_fact_review_history_role
        CHECK (reviewer_role IN ('OWNER', 'ADMIN', 'ANALYST', 'VIEWER'))
);

CREATE INDEX idx_fact_review_history_fact_created
    ON fact_review_history (organisation_id, fact_id, created_at);
