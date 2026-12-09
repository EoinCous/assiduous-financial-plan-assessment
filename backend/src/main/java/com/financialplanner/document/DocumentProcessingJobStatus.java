package com.financialplanner.document;

public enum DocumentProcessingJobStatus {
    QUEUED,
    PROCESSING,
    RETRY_WAIT,
    COMPLETED,
    FAILED,
    CANCELLED
}
