package com.financialplanner.document;

import java.time.Instant;
import java.util.UUID;

public record DocumentVersionSummary(
        UUID id,
        int versionNumber,
        String originalFilename,
        String declaredMimeType,
        String detectedMimeType,
        long fileSizeBytes,
        String sha256,
        UUID duplicateOfVersionId,
        UUID uploadedByUserId,
        DocumentProcessingStatus processingStatus,
        String failureReason,
        DocumentProcessingMetrics processingMetrics,
        Instant createdAt,
        Instant updatedAt) {

    public static DocumentVersionSummary from(DocumentVersion version) {
        return new DocumentVersionSummary(
                version.getId(),
                version.getVersionNumber(),
                version.getOriginalFilename(),
                version.getDeclaredMimeType(),
                version.getDetectedMimeType(),
                version.getFileSizeBytes(),
                version.getSha256(),
                version.getDuplicateOfVersionId(),
                version.getUploadedByUserId(),
                version.getProcessingStatus(),
                version.getFailureReason(),
                version.getProcessingMetrics(),
                version.getCreatedAt(),
                version.getUpdatedAt());
    }
}
