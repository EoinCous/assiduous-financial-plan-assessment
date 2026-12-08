package com.financialplanner.document;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.document-upload")
public record DocumentUploadProperties(
        long maxFileSizeBytes,
        long maxUncompressedSizeBytes,
        int maxArchiveEntries,
        long signedUrlExpirySeconds) {

    public DocumentUploadProperties {
        if (maxFileSizeBytes <= 0 || maxFileSizeBytes >= Integer.MAX_VALUE
                || maxUncompressedSizeBytes < maxFileSizeBytes
                || maxArchiveEntries <= 0 || signedUrlExpirySeconds <= 0
                || signedUrlExpirySeconds > 3600) {
            throw new IllegalArgumentException("Document upload limits and signed URL expiry are invalid.");
        }
    }
}
