package com.financialplanner.document;

import com.fasterxml.jackson.databind.JsonNode;
import com.financialplanner.document.persistence.FactReviewAction;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FactReviewRequest(
        @NotNull FactReviewAction action,
        JsonNode correctedValue,
        @Size(max = 1000) String reason) {
}
