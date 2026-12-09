package com.financialplanner.document;

public enum DocumentProcessingStatus {
    UPLOAD_PENDING,
    UPLOADED,
    QUEUED,
    PROCESSING,
    REVIEW_REQUIRED,
    PARTIAL,
    COMPLETED,
    DUPLICATE,
    FAILED,
    UNSUPPORTED,
    OCR_REQUIRED
}
