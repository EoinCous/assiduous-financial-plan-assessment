package com.financialplanner.document.ocr;

import com.financialplanner.document.DocumentVersion;
import java.util.List;

public interface OcrAdapter {

    OcrResult extract(
            DocumentVersion version,
            byte[] content,
            List<Integer> pageNumbers,
            int maximumOutputCharacters);
}
