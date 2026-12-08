package com.financialplanner.document.parser;

import java.util.Map;
import java.util.UUID;

public record SourceFragment(
        UUID id,
        String fragmentKey,
        int ordinal,
        String formatType,
        String contentType,
        String contentText,
        SourceAnchor anchor,
        Map<String, String> metadata) {
}
