package com.financialplanner.document;

import java.util.UUID;

public record ClaimedDocumentJob(
        UUID jobId,
        UUID organisationId,
        UUID documentId,
        UUID documentVersionId,
        UUID workerId) {
}
