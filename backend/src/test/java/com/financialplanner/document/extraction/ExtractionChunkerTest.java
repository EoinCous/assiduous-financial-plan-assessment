package com.financialplanner.document.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import com.financialplanner.document.parser.SourceAnchor;
import com.financialplanner.document.parser.SourceFragment;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExtractionChunkerTest {

    private final ExtractionChunker chunker = new ExtractionChunker();

    @Test
    void createsMultipleChunksWithoutLosingPageBoundariesOrSourceText() {
        SourceFragment first = fragment(1, "Revenue was EUR 100.\n");
        SourceFragment second = fragment(2, "Operating profit was EUR 25.\n");

        List<ExtractionChunk> chunks = chunker.chunk(List.of(first, second), 20);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks.stream()
                        .flatMap(chunk -> chunk.fragments().stream())
                        .map(SourceFragment::id))
                .contains(first.id(), second.id());
        assertThat(chunks.stream()
                        .flatMap(chunk -> chunk.fragments().stream())
                        .map(SourceFragment::contentText)
                        .collect(java.util.stream.Collectors.joining()))
                .isEqualTo(first.contentText() + second.contentText());
        assertThat(chunks.stream()
                        .flatMap(chunk -> chunk.fragments().stream())
                        .filter(fragment -> fragment.id().equals(first.id()))
                        .allMatch(fragment -> fragment.anchor().pageNumber() == 1))
                .isTrue();
    }

    @Test
    void splitsOversizedFragmentsButKeepsTheParserFragmentId() {
        SourceFragment fragment = fragment(4, "Revenue 100; costs 60; profit 40; margin 40 percent.");

        List<ExtractionChunk> chunks = chunker.chunk(List.of(fragment), 16);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks.stream()
                        .flatMap(chunk -> chunk.fragments().stream())
                        .allMatch(part -> part.id().equals(fragment.id())
                                && part.anchor().equals(fragment.anchor())))
                .isTrue();
        assertThat(chunks.stream()
                        .flatMap(chunk -> chunk.fragments().stream())
                        .map(SourceFragment::contentText)
                        .collect(java.util.stream.Collectors.joining()))
                .isEqualTo(fragment.contentText());
    }

    private static SourceFragment fragment(int page, String text) {
        return new SourceFragment(
                UUID.randomUUID(),
                "page/" + page,
                page,
                "PDF",
                "text/plain",
                text,
                SourceAnchor.pdfPage(page),
                Map.of("pageNumber", Integer.toString(page)));
    }
}
