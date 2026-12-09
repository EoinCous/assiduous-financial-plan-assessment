package com.financialplanner.document.ocr;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.document-processing.ocr")
public class OcrRuntimeProperties {

    private boolean enabled;
    private String command = "ocrmypdf";
    private String languages = "eng";

    @PostConstruct
    void validate() {
        if (command == null || command.isBlank()
                || languages == null
                || !languages.matches("[A-Za-z0-9_+.-]+")) {
            throw new IllegalArgumentException("OCR runtime configuration is invalid.");
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getCommand() {
        return command;
    }

    public void setCommand(String command) {
        this.command = command;
    }

    public String getLanguages() {
        return languages;
    }

    public void setLanguages(String languages) {
        this.languages = languages;
    }
}
