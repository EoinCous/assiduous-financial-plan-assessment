CREATE TABLE document_parse_runs (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_id UUID NOT NULL,
    document_version_id UUID NOT NULL,
    format_type VARCHAR(16) NOT NULL,
    parser_name VARCHAR(100) NOT NULL,
    parser_version VARCHAR(64) NOT NULL,
    layout_schema_version VARCHAR(32) NOT NULL,
    status VARCHAR(24) NOT NULL,
    requires_ocr BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_document_parse_runs_version_tenant
        FOREIGN KEY (document_version_id, document_id, organisation_id)
        REFERENCES document_versions (id, document_id, organisation_id),
    CONSTRAINT uq_document_parse_runs_id_version_tenant
        UNIQUE (id, document_version_id, organisation_id),
    CONSTRAINT ck_document_parse_runs_format
        CHECK (format_type IN ('PDF', 'XLSX', 'CSV', 'DOCX')),
    CONSTRAINT ck_document_parse_runs_status
        CHECK (status IN ('COMPLETED', 'FAILED', 'OCR_REQUIRED'))
);

CREATE INDEX idx_document_parse_runs_version_created
    ON document_parse_runs (organisation_id, document_version_id, created_at DESC);

CREATE TABLE document_contents (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_version_id UUID NOT NULL,
    parse_run_id UUID NOT NULL,
    canonical_text TEXT NOT NULL,
    metadata_json TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_document_contents_parse_run_tenant
        FOREIGN KEY (parse_run_id, document_version_id, organisation_id)
        REFERENCES document_parse_runs (id, document_version_id, organisation_id),
    CONSTRAINT uq_document_contents_parse_run UNIQUE (organisation_id, parse_run_id)
);

CREATE TABLE document_source_fragments (
    id UUID PRIMARY KEY,
    organisation_id UUID NOT NULL,
    document_id UUID NOT NULL,
    document_version_id UUID NOT NULL,
    parse_run_id UUID NOT NULL,
    fragment_key VARCHAR(512) NOT NULL,
    ordinal INTEGER NOT NULL,
    format_type VARCHAR(16) NOT NULL,
    anchor_type VARCHAR(32) NOT NULL,
    content_type VARCHAR(127) NOT NULL,
    content_text TEXT NOT NULL,
    anchor_metadata_json TEXT NOT NULL,
    metadata_json TEXT NOT NULL,
    content_sha256 VARCHAR(64) NOT NULL,
    page_number INTEGER,
    sheet_name VARCHAR(255),
    cell_reference VARCHAR(64),
    row_number INTEGER,
    column_number INTEGER,
    paragraph_reference VARCHAR(512),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_document_fragments_parse_run_tenant
        FOREIGN KEY (parse_run_id, document_version_id, organisation_id)
        REFERENCES document_parse_runs (id, document_version_id, organisation_id),
    CONSTRAINT uq_document_fragments_key
        UNIQUE (organisation_id, document_version_id, fragment_key),
    CONSTRAINT uq_document_fragments_id_version_tenant
        UNIQUE (id, document_version_id, organisation_id),
    CONSTRAINT ck_document_fragments_ordinal CHECK (ordinal > 0),
    CONSTRAINT ck_document_fragments_sha256 CHECK (length(content_sha256) = 64),
    CONSTRAINT ck_document_fragments_anchor
        CHECK (
            (anchor_type = 'PDF_PAGE' AND format_type = 'PDF'
                AND page_number > 0 AND sheet_name IS NULL AND cell_reference IS NULL
                AND row_number IS NULL AND column_number IS NULL AND paragraph_reference IS NULL)
            OR (anchor_type IN ('XLSX_CELL', 'XLSX_RANGE') AND format_type = 'XLSX'
                AND sheet_name IS NOT NULL AND length(sheet_name) > 0
                AND cell_reference IS NOT NULL AND length(cell_reference) > 0
                AND page_number IS NULL AND row_number IS NULL AND column_number IS NULL
                AND paragraph_reference IS NULL)
            OR (anchor_type = 'CSV_ROW' AND format_type = 'CSV'
                AND row_number > 0 AND column_number > 0
                AND page_number IS NULL AND sheet_name IS NULL AND cell_reference IS NULL
                AND paragraph_reference IS NULL)
            OR (anchor_type = 'DOCX_PARAGRAPH' AND format_type = 'DOCX'
                AND paragraph_reference IS NOT NULL AND length(paragraph_reference) > 0
                AND page_number IS NULL AND sheet_name IS NULL AND cell_reference IS NULL
                AND row_number IS NULL AND column_number IS NULL)
        )
);

CREATE INDEX idx_document_fragments_version_order
    ON document_source_fragments (organisation_id, document_version_id, ordinal);
