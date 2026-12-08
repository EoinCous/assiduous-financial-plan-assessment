package com.financialplanner.document;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record DocumentUploadRequest(
        UUID documentId,
        UUID workflowId,
        @NotBlank @Size(max = 255) String displayName,
        @NotBlank @Size(max = 255) String originalFilename,
        @NotBlank @Size(max = 127) String declaredMimeType,
        @Positive long fileSizeBytes) {
}
