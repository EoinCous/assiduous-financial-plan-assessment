package com.financialplanner.document;

import java.util.UUID;

public record ClaimedDocumentDeletionJob(
        UUID jobId,
        UUID organisationId,
        UUID documentId,
        UUID workerId) {
}
