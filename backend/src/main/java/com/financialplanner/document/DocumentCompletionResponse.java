package com.financialplanner.document;

import java.util.UUID;

public record DocumentCompletionResponse(
        UUID documentId,
        UUID versionId,
        DocumentProcessingStatus processingStatus,
        String detectedMimeType,
        long fileSizeBytes,
        String sha256,
        UUID duplicateOfVersionId,
        String failureReason,
        String lastErrorCode,
        DocumentProcessingMetrics processingMetrics) {

    public static DocumentCompletionResponse from(DocumentVersion version) {
        return new DocumentCompletionResponse(
                version.getDocumentId(),
                version.getId(),
                version.getProcessingStatus(),
                version.getDetectedMimeType(),
                version.getFileSizeBytes(),
                version.getSha256(),
                version.getDuplicateOfVersionId(),
                version.getFailureReason(),
                version.getLastErrorCode(),
                version.getProcessingMetrics());
    }
}
