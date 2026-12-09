package com.financialplanner.document;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.financialplanner.document.extraction.CandidateFact;
import com.financialplanner.document.extraction.FactExtractionRequest;
import com.financialplanner.document.extraction.FactExtractionResult;
import com.financialplanner.document.extraction.FactExtractor;
import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MockFactExtractor implements FactExtractor {

    private final ObjectMapper objectMapper = new ObjectMapper();

    public MockFactExtractor() {
    }

    @Override
    public FactExtractionResult extract(FactExtractionRequest request) {
        var fragment = request.fragments().stream()
                .filter(candidate -> Pattern.compile("-?\\d+(?:\\.\\d+)?")
                        .matcher(candidate.contentText()).find())
                .findFirst()
                .orElse(request.fragments().get(0));
        Matcher numberMatcher = Pattern.compile("-?\\d+(?:\\.\\d+)?").matcher(fragment.contentText());
        BigDecimal value = numberMatcher.find()
                ? new BigDecimal(numberMatcher.group())
                : BigDecimal.valueOf(123.45);
        return new FactExtractionResult(
                "MOCK",
                "fixture",
                request.schemaVersion(),
                "TEST",
                "mock-facts-v1",
                List.of(new CandidateFact(
                        "reportedRevenue",
                        "NUMBER",
                        objectMapper.valueToTree(value),
                        "EUR",
                        "currency",
                        "units",
                        "2025-01-01",
                        "2025-12-31",
                        "FY2025",
                        null,
                        "FINANCIAL_PERFORMANCE",
                        "REPORTED",
                        fragment.id().toString(),
                        fragment.contentText(),
                        0.98)));
    }
}
