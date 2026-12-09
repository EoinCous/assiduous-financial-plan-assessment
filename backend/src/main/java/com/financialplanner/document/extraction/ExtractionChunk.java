package com.financialplanner.document.extraction;

import com.financialplanner.document.parser.SourceFragment;
import java.util.List;

public record ExtractionChunk(int index, List<SourceFragment> fragments) {

    public ExtractionChunk {
        if (index < 0 || fragments.isEmpty()) {
            throw new IllegalArgumentException("An extraction chunk must have an index and source fragments.");
        }
        fragments = List.copyOf(fragments);
    }
}
