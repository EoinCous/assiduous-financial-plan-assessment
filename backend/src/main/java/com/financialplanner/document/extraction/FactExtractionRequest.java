package com.financialplanner.document.extraction;

import com.financialplanner.document.parser.SourceFragment;
import java.util.List;

public record FactExtractionRequest(String schemaVersion, List<SourceFragment> fragments) {

    public FactExtractionRequest {
        fragments = List.copyOf(fragments);
    }
}
