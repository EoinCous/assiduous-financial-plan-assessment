package com.financialplanner.document;

public class StorageNotReadyException extends RuntimeException {

    public StorageNotReadyException(String message) {
        super(message);
    }

    public StorageNotReadyException(String message, Throwable cause) {
        super(message, cause);
    }
}
