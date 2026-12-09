package com.financialplanner.document.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class GeminiFactExtractorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void parsesMultipleTypedFactsFromGeminiJsonResponse() throws Exception {
        String response = """
                [
                  {
                    "factName": "revenue",
                    "valueType": "NUMBER",
                    "value": 123.4,
                    "currency": "EUR",
                    "unit": "currency",
                    "scale": "millions",
                    "periodStart": "2025-01-01",
                    "periodEnd": "2025-12-31",
                    "periodLabel": "FY2025",
                    "entityScope": "Group",
                    "category": "FINANCIAL_PERFORMANCE",
                    "factType": "REPORTED",
                    "sourceFragmentId": "f83e7cea-3623-4f82-b11f-0e497af6f3a5",
                    "evidenceQuote": "Revenue EUR 123.4 million",
                    "confidence": 0.9
                  },
                  {
                    "factName": "growth_target",
                    "valueType": "STRING",
                    "value": "Management expects growth to continue",
                    "category": "MANAGEMENT_COMMENTARY",
                    "factType": "MANAGEMENT_STATED",
                    "sourceFragmentId": "f83e7cea-3623-4f82-b11f-0e497af6f3a5",
                    "evidenceQuote": "Management expects growth to continue",
                    "confidence": 0.8
                  }
                ]
                """;

        var candidates = GeminiFactExtractor.parseCandidates(response, objectMapper);

        assertThat(candidates).hasSize(2);
        assertThat(candidates.get(0).currency()).isEqualTo("EUR");
        assertThat(candidates.get(0).periodLabel()).isEqualTo("FY2025");
        assertThat(candidates.get(1).factType()).isEqualTo("MANAGEMENT_STATED");
    }

    @Test
    void rejectsMalformedOrNonArrayGeminiResponses() {
        assertThatThrownBy(() -> GeminiFactExtractor.parseCandidates("{broken", objectMapper))
                .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
        assertThatThrownBy(() -> GeminiFactExtractor.parseCandidates("{\"factName\":\"revenue\"}", objectMapper))
                .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
    }
}
