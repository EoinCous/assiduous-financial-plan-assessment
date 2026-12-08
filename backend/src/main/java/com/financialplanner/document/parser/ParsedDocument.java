package com.financialplanner.document.parser;

import java.util.List;
import java.util.Map;

public record ParsedDocument(
        String formatType,
        String parserName,
        String parserVersion,
        String canonicalText,
        List<SourceFragment> fragments,
        boolean requiresOcr,
        List<Integer> ocrPages,
        Map<String, String> metadata) {

    public ParsedDocument {
        fragments = List.copyOf(fragments);
        ocrPages = List.copyOf(ocrPages);
        metadata = Map.copyOf(metadata);
    }
}
