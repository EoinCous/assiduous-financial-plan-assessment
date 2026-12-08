package com.financialplanner.document.parser;

import com.financialplanner.document.DocumentVersion;

public interface DocumentParser {

    boolean supports(String detectedMimeType);

    ParsedDocument parse(DocumentVersion version, byte[] content);
}
