package com.financialplanner.document;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import jakarta.annotation.PostConstruct;

@Component
@ConfigurationProperties(prefix = "app.document-processing")
public class DocumentProcessingProperties {

    private boolean enabled = true;
    private long pollIntervalMs = 2000;
    private long heartbeatIntervalMs = 30000;
    private long leaseDurationSeconds = 120;
    private int maxAttempts = 4;
    private long retryBaseDelaySeconds = 10;
    private long retryMaxDelaySeconds = 900;
    private int maxPages = 2000;
    private int maxFragments = 100000;
    private int maxCharactersPerFragment = 50000;
    private int maxExtractedTextCharacters = 5000000;
    private long maxOcrProcessingSeconds = 120;
    private int maxOcrOutputCharacters = 1000000;

    @PostConstruct
    void validate() {
        if (pollIntervalMs <= 0
                || heartbeatIntervalMs <= 0
                || leaseDurationSeconds <= 0
                || heartbeatIntervalMs >= leaseDurationSeconds * 500
                || maxAttempts < 1
                || retryBaseDelaySeconds <= 0
                || retryMaxDelaySeconds < retryBaseDelaySeconds
                || maxPages < 1
                || maxFragments < 1
                || maxCharactersPerFragment < 1
                || maxExtractedTextCharacters < maxCharactersPerFragment
                || maxOcrProcessingSeconds < 1
                || maxOcrOutputCharacters < 1) {
            throw new IllegalArgumentException("Document processing limits are invalid.");
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public long getPollIntervalMs() {
        return pollIntervalMs;
    }

    public void setPollIntervalMs(long pollIntervalMs) {
        this.pollIntervalMs = pollIntervalMs;
    }

    public long getHeartbeatIntervalMs() {
        return heartbeatIntervalMs;
    }

    public void setHeartbeatIntervalMs(long heartbeatIntervalMs) {
        this.heartbeatIntervalMs = heartbeatIntervalMs;
    }

    public long getLeaseDurationSeconds() {
        return leaseDurationSeconds;
    }

    public void setLeaseDurationSeconds(long leaseDurationSeconds) {
        this.leaseDurationSeconds = leaseDurationSeconds;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public long getRetryBaseDelaySeconds() {
        return retryBaseDelaySeconds;
    }

    public void setRetryBaseDelaySeconds(long retryBaseDelaySeconds) {
        this.retryBaseDelaySeconds = retryBaseDelaySeconds;
    }

    public long getRetryMaxDelaySeconds() {
        return retryMaxDelaySeconds;
    }

    public void setRetryMaxDelaySeconds(long retryMaxDelaySeconds) {
        this.retryMaxDelaySeconds = retryMaxDelaySeconds;
    }

    public int getMaxPages() {
        return maxPages;
    }

    public void setMaxPages(int maxPages) {
        this.maxPages = maxPages;
    }

    public int getMaxFragments() {
        return maxFragments;
    }

    public void setMaxFragments(int maxFragments) {
        this.maxFragments = maxFragments;
    }

    public int getMaxCharactersPerFragment() {
        return maxCharactersPerFragment;
    }

    public void setMaxCharactersPerFragment(int maxCharactersPerFragment) {
        this.maxCharactersPerFragment = maxCharactersPerFragment;
    }

    public int getMaxExtractedTextCharacters() {
        return maxExtractedTextCharacters;
    }

    public void setMaxExtractedTextCharacters(int maxExtractedTextCharacters) {
        this.maxExtractedTextCharacters = maxExtractedTextCharacters;
    }

    public long getMaxOcrProcessingSeconds() {
        return maxOcrProcessingSeconds;
    }

    public void setMaxOcrProcessingSeconds(long maxOcrProcessingSeconds) {
        this.maxOcrProcessingSeconds = maxOcrProcessingSeconds;
    }

    public int getMaxOcrOutputCharacters() {
        return maxOcrOutputCharacters;
    }

    public void setMaxOcrOutputCharacters(int maxOcrOutputCharacters) {
        this.maxOcrOutputCharacters = maxOcrOutputCharacters;
    }
}
