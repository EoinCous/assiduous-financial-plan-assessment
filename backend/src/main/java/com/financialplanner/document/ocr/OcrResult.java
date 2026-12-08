package com.financialplanner.document.ocr;

import java.util.List;

public record OcrResult(Status status, List<OcrPageText> pages, String safeErrorCode) {

    public OcrResult {
        pages = List.copyOf(pages);
    }

    public enum Status {
        AVAILABLE,
        UNAVAILABLE,
        FAILED
    }

    public record OcrPageText(int pageNumber, String text) {
    }
}
