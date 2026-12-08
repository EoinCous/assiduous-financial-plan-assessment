package com.financialplanner.document;

import com.fasterxml.jackson.databind.JsonNode;
import com.financialplanner.document.persistence.FactReviewStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record DocumentFactResponse(
        UUID id,
        String factName,
        String valueType,
        JsonNode originalValue,
        JsonNode currentValue,
        String currency,
        String unit,
        String scale,
        LocalDate periodStart,
        LocalDate periodEnd,
        String periodLabel,
        String entityScope,
        String evidenceQuote,
        BigDecimal confidence,
        String extractionMethod,
        String pipelineVersion,
        FactReviewStatus reviewStatus,
        UUID reviewedByUserId,
        Instant reviewedAt,
        Instant createdAt,
        SourceAnchorResponse sourceAnchor) {

    public record SourceAnchorResponse(
            UUID fragmentId,
            String formatType,
            String anchorType,
            Integer pageNumber,
            String sheetName,
            String cellReference,
            Integer rowNumber,
            Integer columnNumber,
            String paragraphReference,
            String contentType,
            String supportingText) {
    }
}
