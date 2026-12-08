package com.financialplanner.document;

import java.time.Instant;
import java.util.UUID;

public record DocumentUploadResponse(
        UUID documentId,
        UUID versionId,
        int versionNumber,
        String objectPath,
        String uploadToken,
        Instant expiresAt,
        DocumentProcessingStatus processingStatus) {
}
