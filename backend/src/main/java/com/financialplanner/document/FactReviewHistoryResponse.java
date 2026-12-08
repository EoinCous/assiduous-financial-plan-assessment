package com.financialplanner.document;

import com.fasterxml.jackson.databind.JsonNode;
import com.financialplanner.document.persistence.FactReviewAction;
import java.time.Instant;
import java.util.UUID;

public record FactReviewHistoryResponse(
        UUID id,
        UUID reviewerUserId,
        String reviewerRole,
        FactReviewAction action,
        JsonNode previousValue,
        JsonNode newValue,
        String reason,
        Instant createdAt) {
}
