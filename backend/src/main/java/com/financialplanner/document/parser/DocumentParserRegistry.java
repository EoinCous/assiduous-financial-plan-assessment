package com.financialplanner.document.parser;

import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class DocumentParserRegistry {

    private final List<DocumentParser> parsers;

    public DocumentParserRegistry(List<DocumentParser> parsers) {
        this.parsers = List.copyOf(parsers);
    }

    public DocumentParser parserFor(String detectedMimeType) {
        return parsers.stream()
                .filter(parser -> parser.supports(detectedMimeType))
                .findFirst()
                .orElseThrow(() -> new DocumentParsingException(
                        "UNSUPPORTED_DOCUMENT_FORMAT",
                        "This document format is not supported for processing.",
                        false));
    }
}
