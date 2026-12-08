package com.financialplanner.document.parser;

import com.financialplanner.document.DocumentProcessingProperties;
import com.financialplanner.document.DocumentVersion;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class ParserSupport {

    private ParserSupport() {
    }

    static SourceFragment fragment(
            DocumentVersion version,
            String format,
            String key,
            int ordinal,
            String text,
            SourceAnchor anchor,
            Map<String, String> metadata,
            DocumentProcessingProperties properties) {
        String normalized = text == null ? "" : text.strip();
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.length() > properties.getMaxCharactersPerFragment()) {
            throw new DocumentParsingException(
                    "SOURCE_FRAGMENT_TOO_LARGE",
                    "A source fragment exceeds the configured processing limit.",
                    false);
        }
        UUID id = UUID.nameUUIDFromBytes(
                (version.getId() + ":" + key).getBytes(StandardCharsets.UTF_8));
        return new SourceFragment(
                id,
                key,
                ordinal,
                format,
                "text/plain",
                normalized,
                anchor,
                Map.copyOf(metadata));
    }

    static ParsedDocument parsed(
            String format,
            String parserName,
            String parserVersion,
            List<SourceFragment> fragments,
            boolean requiresOcr,
            List<Integer> ocrPages,
            Map<String, String> metadata,
            DocumentProcessingProperties properties) {
        List<SourceFragment> complete = fragments.stream().filter(fragment -> fragment != null).toList();
        if (complete.size() > properties.getMaxFragments()) {
            throw new DocumentParsingException(
                    "TOO_MANY_SOURCE_FRAGMENTS",
                    "The document contains more source fragments than the configured limit.",
                    false);
        }
        long totalTextLength = complete.stream().mapToLong(fragment -> fragment.contentText().length()).sum();
        if (totalTextLength > properties.getMaxExtractedTextCharacters()) {
            throw new DocumentParsingException(
                    "EXTRACTED_TEXT_LIMIT_EXCEEDED",
                    "The document contains more extracted text than the configured limit.",
                    false);
        }
        String canonicalText = String.join(
                "\n",
                complete.stream().map(SourceFragment::contentText).toList());
        return new ParsedDocument(
                format, parserName, parserVersion, canonicalText, complete, requiresOcr, ocrPages, metadata);
    }

    static List<SourceFragment> newFragmentList() {
        return new ArrayList<>();
    }
}
