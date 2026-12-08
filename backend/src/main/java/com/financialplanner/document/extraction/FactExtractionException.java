package com.financialplanner.document.extraction;

public class FactExtractionException extends RuntimeException {

    private final String errorCode;
    private final boolean retryable;

    public FactExtractionException(String errorCode, String safeMessage, boolean retryable) {
        super(safeMessage);
        this.errorCode = errorCode;
        this.retryable = retryable;
    }

    public FactExtractionException(
            String errorCode, String safeMessage, boolean retryable, Throwable cause) {
        super(safeMessage, cause);
        this.errorCode = errorCode;
        this.retryable = retryable;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
