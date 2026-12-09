CREATE TABLE extracted_fact_source_evidence (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_version_id UUID NOT NULL,
    fact_id UUID NOT NULL,
    source_fragment_id UUID NOT NULL,
    evidence_quote TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_fact_evidence_fact_tenant
        FOREIGN KEY (fact_id, document_version_id, organisation_id)
        REFERENCES extracted_facts (id, document_version_id, organisation_id),
    CONSTRAINT fk_fact_evidence_fragment_tenant
        FOREIGN KEY (source_fragment_id, document_version_id, organisation_id)
        REFERENCES document_source_fragments (id, document_version_id, organisation_id),
    CONSTRAINT uq_fact_evidence_tuple
        UNIQUE (fact_id, source_fragment_id, evidence_quote)
);

CREATE INDEX idx_fact_evidence_fact
    ON extracted_fact_source_evidence (organisation_id, document_version_id, fact_id, created_at);
