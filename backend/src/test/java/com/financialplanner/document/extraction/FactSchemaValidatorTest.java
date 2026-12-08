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
                fragment.id().toString(),
                "EUR 123",
                0.9);
        FactValidationResult result = validator.validate(
                extraction(List.of(candidate)), "fact-schema-v1", List.of(fragment));

        assertThat(result.validFacts()).hasSize(1);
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
