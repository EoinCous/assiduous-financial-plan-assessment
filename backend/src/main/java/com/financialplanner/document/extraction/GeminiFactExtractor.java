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
            List<CandidateFact> candidates =
                    objectMapper.readValue(responseText, new TypeReference<>() {});
            return new FactExtractionResult(
                    "GEMINI",
                    properties.getModel(),
                    request.schemaVersion(),
                    "AI",
                    "gemini-facts-v1",
                    candidates);
        } catch (FactExtractionException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw new FactExtractionException(
                    "GEMINI_REQUEST_FAILED",
                    "The configured fact extractor could not process this document.",
                    true,
                    exception);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new FactExtractionException(
                    "INVALID_EXTRACTOR_RESPONSE",
                    "The configured fact extractor returned an invalid response.",
                    false,
                    exception);
        }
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
                    Return a JSON array with objects containing factName, valueType (NUMBER, STRING, BOOLEAN),
                    value, currency, unit, scale, periodStart, periodEnd, periodLabel, entityScope,
                    sourceFragmentId, evidenceQuote, and confidence.
                    sourceFragmentId must be exactly one supplied fragmentId. evidenceQuote must be copied
                    verbatim from that fragment. Use null for fields that are not stated in the evidence.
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
