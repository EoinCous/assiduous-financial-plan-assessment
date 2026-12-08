CREATE TABLE workflows (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    name VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_by_user_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_workflows_organisation
        FOREIGN KEY (organisation_id) REFERENCES organisations (id) ON DELETE CASCADE,
    CONSTRAINT uq_workflows_id_organisation
        UNIQUE (id, organisation_id),
    CONSTRAINT ck_workflows_name_not_blank
        CHECK (length(btrim(name)) > 0),
    CONSTRAINT ck_workflows_status
        CHECK (status IN (
            'BLOCKED',
            'READY',
            'IN_PROGRESS',
            'AWAITING_REVIEW',
            'NEEDS_CHANGES',
            'COMPLETED',
            'FAILED',
            'CANCELLED'
        ))
);

CREATE INDEX idx_workflows_organisation_status_updated
    ON workflows (organisation_id, status, updated_at);

CREATE TABLE workflow_stages (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    workflow_id UUID NOT NULL,
    stage_type VARCHAR(32) NOT NULL,
    sequence_order INTEGER NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_workflow_stages_workflow_organisation
        FOREIGN KEY (workflow_id, organisation_id)
        REFERENCES workflows (id, organisation_id)
        ON DELETE CASCADE,
    CONSTRAINT uq_workflow_stages_organisation_workflow_type
        UNIQUE (organisation_id, workflow_id, stage_type),
    CONSTRAINT uq_workflow_stages_organisation_workflow_sequence
        UNIQUE (organisation_id, workflow_id, sequence_order),
    CONSTRAINT ck_workflow_stages_sequence
        CHECK (
            (stage_type = 'DOCUMENT_INGESTION' AND sequence_order = 1)
            OR (stage_type = 'ASSUMPTIONS' AND sequence_order = 2)
            OR (stage_type = 'HISTORICAL_FINANCIALS' AND sequence_order = 3)
            OR (stage_type = 'FORECAST' AND sequence_order = 4)
            OR (stage_type = 'REPORTING' AND sequence_order = 5)
        ),
    CONSTRAINT ck_workflow_stages_status
        CHECK (status IN (
            'BLOCKED',
            'READY',
            'IN_PROGRESS',
            'AWAITING_REVIEW',
            'APPROVED',
            'NEEDS_CHANGES',
            'FAILED',
            'SKIPPED'
        ))
);

CREATE INDEX idx_workflow_stages_organisation_status
    ON workflow_stages (organisation_id, status);
