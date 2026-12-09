package com.financialplanner.document.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.financialplanner.document.MockFactExtractor;
import com.financialplanner.document.parser.SourceAnchor;
import com.financialplanner.document.parser.SourceFragment;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FactSchemaValidatorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final FactSchemaValidator validator = new FactSchemaValidator();

    @Test
    void acceptsFactsOnlyWhenTheSourceFragmentAndEvidenceQuoteAreValid() {
        SourceFragment fragment = fragment("Reported revenue: EUR 123");
        CandidateFact candidate = new CandidateFact(
                "revenue",
                "NUMBER",
                objectMapper.valueToTree(123),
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
                "EUR 123",
                0.9);
        FactValidationResult result = validator.validate(
                extraction(List.of(candidate)), "fact-schema-v1", List.of(fragment));

        assertThat(result.validFacts()).hasSize(1);
        assertThat(result.failures()).isEmpty();
    }

    @Test
    void acceptsMultipleNarrativeAndNumericFactsWithPeriodsAndCurrencyFromOneFragment() {
        SourceFragment fragment = fragment(
                "FY2025 revenue was EUR 123 million. Management expects growth to continue.");
        CandidateFact revenue = candidate(
                "revenue", "NUMBER", objectMapper.valueToTree(123), "EUR",
                "EUR 123 million", fragment, "FINANCIAL_PERFORMANCE", "REPORTED");
        CandidateFact outlook = candidate(
                "management_growth_outlook",
                "STRING",
                objectMapper.valueToTree("expects growth to continue"),
                null,
                "Management expects growth to continue.",
                fragment,
                "MANAGEMENT_COMMENTARY",
                "MANAGEMENT_STATED");

        FactValidationResult result = validator.validate(
                extraction(List.of(revenue, outlook)), "fact-schema-v1", List.of(fragment));

        assertThat(result.validFacts()).hasSize(2);
        assertThat(result.validFacts())
                .extracting(fact -> fact.candidate().factType())
                .containsExactly("REPORTED", "MANAGEMENT_STATED");
        assertThat(result.failures()).isEmpty();
    }

    @Test
    void rejectsUnknownFragmentsEvidenceMismatchesAndInvalidPeriods() {
        SourceFragment fragment = fragment("Reported revenue: EUR 123");
        CandidateFact unknownSource = new CandidateFact(
                "revenue",
                "NUMBER",
                objectMapper.valueToTree(123),
                "EUR",
                null,
                null,
                "2025-12-31",
                "2025-01-01",
                null,
                null,
                "FINANCIAL_PERFORMANCE",
                "REPORTED",
                UUID.randomUUID().toString(),
                "EUR 123",
                0.9);
        CandidateFact badEvidence = new CandidateFact(
                "revenue",
                "NUMBER",
                objectMapper.valueToTree(123),
                "EUR",
                null,
                null,
                "2025-12-31",
                "2025-01-01",
                null,
                null,
                "FINANCIAL_PERFORMANCE",
                "REPORTED",
                fragment.id().toString(),
                "Invented evidence",
                0.9);

        FactValidationResult result = validator.validate(
                extraction(List.of(unknownSource, badEvidence)), "fact-schema-v1", List.of(fragment));

        assertThat(result.validFacts()).isEmpty();
        assertThat(result.failures())
                .extracting(FactValidationFailure::errorCode)
                .contains(
                        "INVALID_PERIOD",
                        "UNKNOWN_SOURCE_FRAGMENT",
                        "EVIDENCE_NOT_IN_SOURCE");
    }

    @Test
    void rejectsValuesNotPresentInEvidenceAndAcceptsCommonNumberFormatting() {
        SourceFragment fragment = fragment("Revenue was EUR 1,234.50; operating costs were EUR 123,45.");
        CandidateFact unsupported = candidate(
                "revenue", "NUMBER", objectMapper.valueToTree(1234), "EUR",
                "Revenue was EUR 1,234.50", fragment, "FINANCIAL_PERFORMANCE", "REPORTED");
        CandidateFact groupedNumber = candidate(
                "revenue", "NUMBER", objectMapper.valueToTree(1234.50), "EUR",
                "Revenue was EUR 1,234.50", fragment, "FINANCIAL_PERFORMANCE", "REPORTED");
        CandidateFact decimalComma = candidate(
                "operating_costs", "NUMBER", objectMapper.valueToTree(123.45), "EUR",
                "operating costs were EUR 123,45", fragment, "COSTS", "REPORTED");

        FactValidationResult result = validator.validate(
                extraction(List.of(unsupported, groupedNumber, decimalComma)),
                "fact-schema-v1",
                List.of(fragment));

        assertThat(result.validFacts()).hasSize(2);
        assertThat(result.failures())
                .extracting(FactValidationFailure::errorCode)
                .containsExactly("VALUE_NOT_IN_EVIDENCE");
    }

    @Test
    void rejectsInvalidSchemaVersionAndMismatchedValueType() {
        CandidateFact candidate = new CandidateFact(
                "revenue",
                "NUMBER",
                objectMapper.valueToTree("not a number"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "FINANCIAL_PERFORMANCE",
                "REPORTED",
                UUID.randomUUID().toString(),
                "value",
                null);

        FactValidationResult result = validator.validate(
                extraction(List.of(candidate)), "fact-schema-v2", List.of(fragment("value")));

        assertThat(result.failures())
                .extracting(FactValidationFailure::errorCode)
                .contains("SCHEMA_VERSION_MISMATCH");
        FactValidationResult badValue = validator.validate(
                extraction(List.of(candidate)), "fact-schema-v1", List.of(fragment("value")));
        assertThat(badValue.failures())
                .extracting(FactValidationFailure::errorCode)
                .contains("INVALID_FACT_VALUE");
    }

    @Test
    void mockExtractorProducesRepeatableCandidatesWithParserFragmentReferences() {
        SourceFragment fragment = fragment("Reported revenue: EUR 123");
        FactExtractionResult result = new MockFactExtractor()
                .extract(new FactExtractionRequest("fact-schema-v1", List.of(fragment)));

        assertThat(result.candidates()).singleElement().satisfies(candidate -> {
            assertThat(candidate.sourceFragmentId()).isEqualTo(fragment.id().toString());
            assertThat(candidate.evidenceQuote()).isEqualTo(fragment.contentText());
        });
        assertThat(validator.validate(result, "fact-schema-v1", List.of(fragment)).validFacts())
                .hasSize(1);
    }

    private FactExtractionResult extraction(List<CandidateFact> candidates) {
        return new FactExtractionResult(
                "MOCK", "fixture", "fact-schema-v1", "TEST", "mock-v1", candidates);
    }

    private CandidateFact candidate(
            String name,
            String type,
            com.fasterxml.jackson.databind.JsonNode value,
            String currency,
            String quote,
            SourceFragment fragment,
            String category,
            String factType) {
        return new CandidateFact(
                name,
                type,
                value,
                currency,
                null,
                null,
                "2025-01-01",
                "2025-12-31",
                "FY2025",
                null,
                category,
                factType,
                fragment.id().toString(),
                quote,
                0.9);
    }

    private static SourceFragment fragment(String text) {
        return new SourceFragment(
                UUID.randomUUID(),
                "row/1/column/1",
                1,
                "CSV",
                "text/plain",
                text,
                SourceAnchor.csvCell(1, 1),
                Map.of("recordNumber", "1", "columnNumber", "1"));
    }
}
