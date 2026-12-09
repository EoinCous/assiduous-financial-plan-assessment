package com.financialplanner.document;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DocumentSummary(
        UUID id,
        UUID organisationId,
        UUID workflowId,
        String displayName,
        UUID createdByUserId,
        Instant createdAt,
        Instant updatedAt,
        DocumentLifecycleStatus lifecycleStatus,
        String deletionErrorCode,
        List<DocumentVersionSummary> versions) {

    public static DocumentSummary from(Document document, List<DocumentVersion> versions) {
        return new DocumentSummary(
                document.getId(),
                document.getOrganisationId(),
                document.getWorkflowId(),
                document.getDisplayName(),
                document.getCreatedByUserId(),
                document.getCreatedAt(),
                document.getUpdatedAt(),
                document.getLifecycleStatus(),
                document.getDeletionErrorCode(),
                versions.stream().map(DocumentVersionSummary::from).toList());
    }
}
