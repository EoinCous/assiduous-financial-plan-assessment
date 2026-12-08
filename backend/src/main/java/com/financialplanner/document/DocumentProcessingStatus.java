package com.financialplanner.document;

public enum DocumentProcessingStatus {
    PENDING_UPLOAD,
    QUEUED,
    PROCESSING,
    AWAITING_REVIEW,
    COMPLETED,
    DUPLICATE,
    FAILED
}
