package com.financialplanner.document.ocr;

import com.financialplanner.document.DocumentVersion;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class UnavailableOcrAdapter implements OcrAdapter {

    @Override
    public OcrResult extract(
            DocumentVersion version,
            byte[] content,
            List<Integer> pageNumbers,
            int maximumOutputCharacters) {
        return new OcrResult(OcrResult.Status.UNAVAILABLE, List.of(), "OCR_ADAPTER_UNAVAILABLE");
    }
}
