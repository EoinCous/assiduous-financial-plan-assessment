package com.financialplanner.document.extraction;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class FactExtractorConfiguration {

    @Bean
    @ConditionalOnProperty(name = "app.extraction.gemini.enabled", havingValue = "true")
    public FactExtractor geminiFactExtractor(
            RestClient.Builder builder,
            ObjectMapper objectMapper,
            GeminiExtractionProperties properties) {
        return new GeminiFactExtractor(builder, objectMapper, properties);
    }

    @Bean
    @ConditionalOnProperty(
            name = "app.extraction.gemini.enabled",
            havingValue = "false",
            matchIfMissing = true)
    public FactExtractor unavailableFactExtractor() {
        return new UnavailableFactExtractor();
    }
}
