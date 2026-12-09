package com.financialplanner.document.extraction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.ResourceAccessException;

public class GeminiFactExtractor implements FactExtractor {

    private static final String API_BASE_URL =
            "https://generativelanguage.googleapis.com/v1beta";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final GeminiExtractionProperties properties;

    public GeminiFactExtractor(
            RestClient.Builder builder,
            ObjectMapper objectMapper,
            GeminiExtractionProperties properties) {
        if (properties.getApiKey().isBlank()
                || properties.getModel().isBlank()
                || !properties.getModel().matches("[A-Za-z0-9._-]{1,128}")
                || properties.getTimeoutSeconds() < 1
                || properties.getTimeoutSeconds() > 300) {
            throw new IllegalStateException(
                    "Gemini extraction requires a server-side API key and approved model/timeout configuration.");
        }
        var requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(Duration.ofSeconds(properties.getTimeoutSeconds()));
        this.restClient = builder.baseUrl(API_BASE_URL).requestFactory(requestFactory).build();
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    public FactExtractionResult extract(FactExtractionRequest request) {
        String prompt = createPrompt(request);
        Map<String, Object> payload = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of("responseMimeType", "application/json"));
        try {
            JsonNode response = restClient.post()
                    .uri("/models/" + properties.getModel() + ":generateContent")
                    .header("x-goog-api-key", properties.getApiKey())
                    .body(payload)
                    .retrieve()
                    .body(JsonNode.class);
            String responseText = response.path("candidates")
                    .path(0)
                    .path("content")
                    .path("parts")
                    .path(0)
                    .path("text")
                    .asText(null);
            if (responseText == null || responseText.isBlank()) {
                throw new FactExtractionException(
                        "EMPTY_EXTRACTOR_RESPONSE",
                        "The configured fact extractor returned no structured facts.",
                        true);
            }
            List<CandidateFact> candidates = parseCandidates(responseText, objectMapper);
            return new FactExtractionResult(
                    "GEMINI",
                    properties.getModel(),
                    request.schemaVersion(),
                    "AI",
                    "gemini-facts-v1",
                    candidates);
        } catch (FactExtractionException exception) {
            throw exception;
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            throw new FactExtractionException(
                    "GEMINI_REQUEST_FAILED",
                    "The configured fact extractor could not process this document.",
                    status == 429 || status >= 500,
                    exception);
        } catch (ResourceAccessException exception) {
            throw new FactExtractionException(
                    "GEMINI_REQUEST_FAILED",
                    "The configured fact extractor could not process this document.",
                    true,
                    exception);
        } catch (RestClientException exception) {
            throw new FactExtractionException(
                    "GEMINI_REQUEST_FAILED",
                    "The configured fact extractor could not process this document.",
                    false,
                    exception);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new FactExtractionException(
                    "INVALID_EXTRACTOR_RESPONSE",
                    "The configured fact extractor returned an invalid response.",
                    false,
                    exception);
        }
    }

    static List<CandidateFact> parseCandidates(String responseText, ObjectMapper objectMapper)
            throws JsonProcessingException {
        JsonNode json = objectMapper.readTree(responseText);
        if (json == null || !json.isArray()) {
            throw new JsonProcessingException("The extractor response must be a JSON array.") {};
        }
        return objectMapper.convertValue(json, new TypeReference<>() {});
    }

    private String createPrompt(FactExtractionRequest request) {
        List<Map<String, String>> fragments = request.fragments().stream()
                .map(fragment -> Map.of(
                        "fragmentId", fragment.id().toString(),
                        "content", fragment.contentText()))
                .toList();
        try {
            String serialized = objectMapper.writeValueAsString(fragments);
            return """
                    Extract only explicit, source-supported candidate facts from the supplied fragments.
                    Do not calculate financial statements, infer missing values, or create source locations.
                    Return a JSON array of evidence-backed facts with factName, valueType
                    (NUMBER, STRING, BOOLEAN), value, currency, unit, scale, periodStart, periodEnd,
                    periodLabel, entityScope, category, factType, sourceFragmentId, evidenceQuote,
                    and confidence.
                    Capture company identity and reporting context; financial performance including
                    revenue, cost of sales, gross profit/margin, EBITDA, operating and net profit,
                    historical values, growth and segment/division results; balance-sheet cash,
                    receivables, payables, borrowings, assets, liabilities and equity; operating,
                    investing and financing cash flow and capital expenditure; disclosed costs and
                    investment; and company-specific operational/commercial drivers such as
                    customers, accounts, transaction volumes, shipments, take rate, pricing,
                    revenue per customer/transaction, headcount, recurring revenue or churn when
                    present in the source. Also capture meaningful management commentary, targets,
                    strategies, risks, market expectations and assumptions as STRING values.
                    Use category values COMPANY_INFORMATION, FINANCIAL_PERFORMANCE, BALANCE_SHEET,
                    CASH_FLOW, OPERATIONS, COSTS, MANAGEMENT_COMMENTARY, or OTHER.
                    Use factType REPORTED for historical disclosed facts, CALCULATED only when the
                    source explicitly provides the inputs for a transparent calculation, and
                    MANAGEMENT_STATED for forecasts, targets, assumptions or commentary. Never
                    present forecasts or targets as reported historical values. Do not invent,
                    infer, or fill gaps. Identify relevant business-specific drivers from the
                    document; do not assume a business model or metric that is not disclosed.
                    factName must be a stable identifier matching ^[A-Za-z][A-Za-z0-9_.-]{0,127}$.
                    Prefer lowercase snake_case metric names, such as group_turnover or profit_after_tax.
                    Do not use spaces, display labels, parentheses, or other characters outside that pattern.
                    Keep reporting periods in the period fields, not in factName.
                    Emit multiple distinct facts when supported by one fragment. sourceFragmentId
                    must be exactly one supplied fragmentId. evidenceQuote must be copied verbatim
                    from that fragment and support the value and period. Preserve units, currency,
                    fiscal periods and entity scope exactly. Use null only for fields not stated in
                    the evidence. Return [] when no facts are supported.
                    Schema version: %s
                    Fragments: %s
                    """.formatted(request.schemaVersion(), serialized);
        } catch (JsonProcessingException exception) {
            throw new FactExtractionException(
                    "FACT_INPUT_SERIALIZATION_FAILED",
                    "The parser output could not be prepared for fact extraction.",
                    false,
                    exception);
        }
    }
}
