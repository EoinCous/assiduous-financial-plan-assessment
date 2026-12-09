package com.financialplanner.document.ocr;

import com.financialplanner.document.DocumentVersion;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "app.document-processing.ocr",
        name = "enabled",
        havingValue = "false",
        matchIfMissing = true)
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
