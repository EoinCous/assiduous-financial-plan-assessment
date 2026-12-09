package com.financialplanner.document.extraction;

import com.fasterxml.jackson.databind.JsonNode;

public record CandidateFact(
        String factName,
        String valueType,
        JsonNode value,
        String currency,
        String unit,
        String scale,
        String periodStart,
        String periodEnd,
        String periodLabel,
        String entityScope,
        String category,
        String factType,
        String sourceFragmentId,
        String evidenceQuote,
        Double confidence) {
}
