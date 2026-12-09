package com.financialplanner.document;

import java.util.UUID;

public record DocumentDeletionResponse(
        UUID documentId,
        DocumentLifecycleStatus lifecycleStatus,
        String errorCode) {
}
