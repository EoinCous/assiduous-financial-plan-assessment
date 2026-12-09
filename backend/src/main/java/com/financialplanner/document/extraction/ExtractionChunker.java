package com.financialplanner.document.extraction;

import com.financialplanner.document.parser.SourceFragment;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ExtractionChunker {

    public List<ExtractionChunk> chunk(List<SourceFragment> fragments, int maxCharacters) {
        if (maxCharacters < 1) {
            throw new IllegalArgumentException("The extraction chunk size must be positive.");
        }
        List<ExtractionChunk> chunks = new ArrayList<>();
        List<SourceFragment> current = new ArrayList<>();
        int currentCharacters = 0;
        for (SourceFragment fragment : fragments) {
            List<SourceFragment> parts = split(fragment, maxCharacters);
            for (SourceFragment part : parts) {
                int length = part.contentText().length();
                if (!current.isEmpty() && currentCharacters + length > maxCharacters) {
                    chunks.add(new ExtractionChunk(chunks.size(), current));
                    current = new ArrayList<>();
                    currentCharacters = 0;
                }
                current.add(part);
                currentCharacters += length;
            }
        }
        if (!current.isEmpty()) {
            chunks.add(new ExtractionChunk(chunks.size(), current));
        }
        return List.copyOf(chunks);
    }

    private List<SourceFragment> split(SourceFragment fragment, int maxCharacters) {
        String text = fragment.contentText();
        if (text.length() <= maxCharacters) {
            return List.of(fragment);
        }
        List<SourceFragment> parts = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + maxCharacters, text.length());
            if (end < text.length()) {
                int boundary = text.lastIndexOf('\n', end);
                if (boundary <= start + maxCharacters / 2) {
                    boundary = text.lastIndexOf(' ', end);
                }
                if (boundary > start + maxCharacters / 2) {
                    end = boundary + 1;
                }
            }
            String content = text.substring(start, end);
            if (!content.isEmpty()) {
                parts.add(new SourceFragment(
                        fragment.id(),
                        fragment.fragmentKey(),
                        fragment.ordinal(),
                        fragment.formatType(),
                        fragment.contentType(),
                        content,
                        fragment.anchor(),
                        fragment.metadata()));
            }
            start = end;
        }
        return parts;
    }
}
