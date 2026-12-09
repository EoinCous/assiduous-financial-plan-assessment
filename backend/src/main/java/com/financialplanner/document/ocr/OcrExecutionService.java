package com.financialplanner.document.ocr;

import com.financialplanner.document.DocumentProcessingProperties;
import com.financialplanner.document.DocumentVersion;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class OcrExecutionService {

    private final OcrAdapter adapter;
    private final DocumentProcessingProperties properties;
    private final ExecutorService executor;

    public OcrExecutionService(
            OcrAdapter adapter,
            DocumentProcessingProperties properties,
            @Qualifier("ocrExecutor") ExecutorService executor) {
        this.adapter = adapter;
        this.properties = properties;
        this.executor = executor;
    }

    public OcrResult extract(DocumentVersion version, byte[] content, List<Integer> pageNumbers) {
        Future<OcrResult> future = executor.submit(() -> adapter.extract(
                version,
                content,
                pageNumbers,
                properties.getMaxOcrOutputCharacters()));
        try {
            OcrResult result = future.get(properties.getMaxOcrProcessingSeconds(), TimeUnit.SECONDS);
            validateResult(result, pageNumbers);
            return result;
        } catch (TimeoutException exception) {
            future.cancel(true);
            throw new OcrProcessingException(
                    "OCR_PROCESSING_TIMEOUT", "OCR exceeded the configured time limit.", false, exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            throw new OcrProcessingException(
                    "OCR_PROCESSING_INTERRUPTED", "OCR processing was interrupted.", true, exception);
        } catch (java.util.concurrent.ExecutionException exception) {
            if (exception.getCause() instanceof OcrProcessingException ocrException) {
                throw ocrException;
            }
            throw new OcrProcessingException(
                    "OCR_PROCESSING_FAILED",
                    "OCR could not process the requested pages.",
                    true,
                    exception.getCause());
        }
    }

    private void validateResult(OcrResult result, List<Integer> requestedPages) {
        if (result == null || result.status() == null || result.pages() == null) {
            throw new OcrProcessingException(
                    "INVALID_OCR_RESPONSE", "The OCR adapter returned an invalid result.", false);
        }
        long totalCharacters = 0;
        java.util.Set<Integer> seenPages = new java.util.HashSet<>();
        for (OcrResult.OcrPageText page : result.pages()) {
            if (page == null || !requestedPages.contains(page.pageNumber())
                    || !seenPages.add(page.pageNumber())
                    || page.text() == null || page.text().isBlank()) {
                throw new OcrProcessingException(
                        "INVALID_OCR_SOURCE_REFERENCE",
                        "The OCR adapter returned an invalid page reference or empty text.",
                        false);
            }
            totalCharacters += page.text().length();
            if (totalCharacters > properties.getMaxOcrOutputCharacters()) {
                throw new OcrProcessingException(
                        "OCR_OUTPUT_LIMIT_EXCEEDED",
                        "OCR output exceeds the configured character limit.",
                        false);
            }
        }
        if (result.status() == OcrResult.Status.AVAILABLE && result.pages().isEmpty()) {
            throw new OcrProcessingException(
                    "EMPTY_OCR_RESPONSE", "OCR returned no page text.", false);
        }
        if (result.status() == OcrResult.Status.AVAILABLE
                && seenPages.size() != requestedPages.size()) {
            throw new OcrProcessingException(
                    "INCOMPLETE_OCR_RESPONSE",
                    "The OCR adapter did not return text for every requested page.",
                    false);
        }
    }
}
