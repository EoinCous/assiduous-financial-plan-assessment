ALTER TABLE document_versions
    ADD COLUMN total_pages INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions ADD COLUMN parsed_pages INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions ADD COLUMN pages_without_text INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions ADD COLUMN pages_processed_with_ocr INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions ADD COLUMN total_chunks INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions ADD COLUMN processed_chunks INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions ADD COLUMN failed_chunks INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions ADD COLUMN facts_generated INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions ADD COLUMN facts_accepted INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions ADD COLUMN facts_rejected INTEGER NOT NULL DEFAULT 0;
ALTER TABLE document_versions
    ADD COLUMN rejection_reasons_json VARCHAR(4000) NOT NULL DEFAULT '{}';

ALTER TABLE document_versions
    DROP CONSTRAINT ck_document_versions_status;

ALTER TABLE document_versions
    ADD CONSTRAINT ck_document_versions_status
        CHECK (processing_status IN (
            'UPLOAD_PENDING',
            'UPLOADED',
            'QUEUED',
            'PROCESSING',
            'REVIEW_REQUIRED',
            'PARTIAL',
            'COMPLETED',
            'DUPLICATE',
            'FAILED',
            'UNSUPPORTED',
            'OCR_REQUIRED'
        ));

ALTER TABLE document_versions
    ADD CONSTRAINT ck_document_versions_processing_metrics
        CHECK (
            total_pages >= 0 AND parsed_pages >= 0 AND pages_without_text >= 0
            AND pages_processed_with_ocr >= 0 AND total_chunks >= 0
            AND processed_chunks >= 0 AND failed_chunks >= 0
            AND facts_generated >= 0 AND facts_accepted >= 0 AND facts_rejected >= 0
            AND processed_chunks + failed_chunks <= total_chunks
        );
