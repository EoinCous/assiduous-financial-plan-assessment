package com.financialplanner.document;

import com.financialplanner.document.extraction.FactExtractionException;
import com.financialplanner.document.extraction.FactExtractionRequest;
import com.financialplanner.document.extraction.FactExtractor;
import com.financialplanner.document.extraction.ExtractionChunk;
import com.financialplanner.document.extraction.ExtractionChunker;
import com.financialplanner.document.extraction.FactExtractionResult;
import com.financialplanner.document.extraction.FactEvidence;
import com.financialplanner.document.extraction.FactValidationFailure;
import com.financialplanner.document.extraction.FactValidationResult;
import com.financialplanner.document.extraction.ValidatedFact;
import com.financialplanner.document.extraction.FactSchemaValidator;
import com.financialplanner.document.ocr.OcrExecutionService;
import com.financialplanner.document.ocr.OcrProcessingException;
import com.financialplanner.document.ocr.OcrResult;
import com.financialplanner.document.parser.DocumentParserRegistry;
import com.financialplanner.document.parser.DocumentParsingException;
import com.financialplanner.document.parser.ParsedDocument;
import com.financialplanner.document.parser.SourceAnchor;
import com.financialplanner.document.parser.SourceFragment;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DocumentProcessingWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentProcessingWorker.class);
    private static final String FACT_SCHEMA_VERSION = "fact-schema-v2";

    private final UUID workerId = UUID.randomUUID();
    private final Map<UUID, ClaimedDocumentJob> runningJobs = new ConcurrentHashMap<>();
    private final DocumentJobClaimService claimService;
    private final DocumentProcessingFinalizer finalizer;
    private final DocumentStorage storage;
    private final DocumentVersionRepository versionRepository;
    private final FileValidationService fileValidationService;
    private final DocumentUploadProperties uploadProperties;
    private final DocumentProcessingProperties processingProperties;
    private final DocumentParserRegistry parserRegistry;
    private final OcrExecutionService ocrExecutionService;
    private final FactExtractor factExtractor;
    private final FactSchemaValidator factSchemaValidator;
    private final ExtractionChunker extractionChunker;
    private final TaskExecutor executor;

    public DocumentProcessingWorker(
            DocumentJobClaimService claimService,
            DocumentProcessingFinalizer finalizer,
            DocumentStorage storage,
            DocumentVersionRepository versionRepository,
            FileValidationService fileValidationService,
            DocumentUploadProperties uploadProperties,
            DocumentProcessingProperties processingProperties,
            DocumentParserRegistry parserRegistry,
            OcrExecutionService ocrExecutionService,
            FactExtractor factExtractor,
            FactSchemaValidator factSchemaValidator,
            ExtractionChunker extractionChunker,
            @Qualifier("documentProcessingExecutor") TaskExecutor executor) {
        this.claimService = claimService;
        this.finalizer = finalizer;
        this.storage = storage;
        this.versionRepository = versionRepository;
        this.fileValidationService = fileValidationService;
        this.uploadProperties = uploadProperties;
        this.processingProperties = processingProperties;
        this.parserRegistry = parserRegistry;
        this.ocrExecutionService = ocrExecutionService;
        this.factExtractor = factExtractor;
        this.factSchemaValidator = factSchemaValidator;
        this.extractionChunker = extractionChunker;
        this.executor = executor;
    }

    @Scheduled(fixedDelayString = "${app.document-processing.poll-interval-ms:2000}")
    public void poll() {
        if (!processingProperties.isEnabled()) {
            return;
        }
        claimService.claim(workerId).ifPresent(this::dispatch);
    }

    @Scheduled(fixedDelayString = "${app.document-processing.heartbeat-interval-ms:30000}")
    public void renewActiveLeases() {
        if (!processingProperties.isEnabled()) {
            return;
        }
        for (ClaimedDocumentJob claimed : new ArrayList<>(runningJobs.values())) {
            if (!claimService.renewLease(claimed)) {
                runningJobs.remove(claimed.jobId());
            }
        }
    }

    private void dispatch(ClaimedDocumentJob claimed) {
        runningJobs.put(claimed.jobId(), claimed);
        try {
            executor.execute(() -> process(claimed));
        } catch (RuntimeException exception) {
            runningJobs.remove(claimed.jobId());
            finalizer.fail(
                    claimed,
                    "WORKER_CAPACITY_EXCEEDED",
                    "The document is queued for processing but the worker is temporarily unavailable.",
                    true);
        }
    }

    private void process(ClaimedDocumentJob claimed) {
        try {
            processDocument(claimed);
        } catch (DocumentParsingException exception) {
            finalizeFailure(claimed, exception.getErrorCode(), exception.getMessage(), exception.isRetryable());
        } catch (FactExtractionException exception) {
            finalizeFailure(claimed, exception.getErrorCode(), exception.getMessage(), exception.isRetryable());
        } catch (OcrProcessingException exception) {
            finalizeFailure(claimed, exception.getErrorCode(), exception.getMessage(), exception.isRetryable());
        } catch (StorageNotReadyException exception) {
            finalizeFailure(
                    claimed,
                    "DOCUMENT_STORAGE_UNAVAILABLE",
                    "The document file could not be retrieved for processing.",
                    true);
        } catch (DocumentValidationException exception) {
            finalizeFailure(
                    claimed,
                    "DOCUMENT_VALIDATION_FAILED",
                    exception.getMessage(),
                    false);
        } catch (RuntimeException exception) {
            LOGGER.error(
                    "Document processing failed jobId={} errorCode=DOCUMENT_PROCESSING_FAILED",
                    claimed.jobId());
            finalizeFailure(
                    claimed,
                    "DOCUMENT_PROCESSING_FAILED",
                    "The document could not be processed. Retry later or contact support.",
                    true);
        } finally {
            runningJobs.remove(claimed.jobId());
        }
    }

    private void processDocument(ClaimedDocumentJob claimed) {
        DocumentVersion version = versionRepository
                .findByOrganisationIdAndDocumentIdAndId(
                        claimed.organisationId(), claimed.documentId(), claimed.documentVersionId())
                .orElseThrow(DocumentNotFoundException::new);
        StorageKey key = StorageKey.fromValue(version.getStorageObjectKey());
        if (!key.organisationId().equals(claimed.organisationId())
                || !key.documentId().equals(claimed.documentId())
                || !key.versionId().equals(claimed.documentVersionId())) {
            throw new StorageNotReadyException("The document object key does not match its tenant metadata.");
        }
        DocumentStorage.StoredObject stored = storage.retrieve(key)
                .orElseThrow(() -> new StorageNotReadyException(
                        "The document object is not available in Storage."));
        byte[] content = readBounded(stored, version);
        FileValidationService.ValidationResult validation = fileValidationService.validate(
                version.getOriginalFilename(), version.getDeclaredMimeType(), content);
        if (stored.contentType() != null
                && !stored.contentType().split(";", 2)[0].trim()
                        .equalsIgnoreCase(validation.detectedMimeType())) {
            throw new DocumentValidationException(
                    "The stored object content type does not match its file contents.");
        }

        ParsedDocument parsed = parserRegistry.parserFor(validation.detectedMimeType())
                .parse(version, content);
        int totalPages = parsePositiveInt(parsed.metadata().get("pageCount"));
        int directTextPages = parsed.fragments().stream()
                .map(fragment -> fragment.anchor().pageNumber())
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet())
                .size();
        int pagesWithoutText = Math.max(0, totalPages - directTextPages);
        int pagesProcessedWithOcr = 0;
        if (parsed.requiresOcr()) {
            OcrResult ocrResult = ocrExecutionService.extract(version, content, parsed.ocrPages());
            if (ocrResult.status() == OcrResult.Status.UNAVAILABLE) {
                persistMetrics(claimed, new DocumentProcessingMetrics(
                        totalPages,
                        directTextPages,
                        pagesWithoutText,
                        0,
                        0,
                        0,
                        0,
                        0,
                        0,
                        0,
                        "{}"));
                finalizer.complete(
                        claimed,
                        new ProcessingArtifacts(
                                parsed,
                                null,
                                null,
                                DocumentProcessingStatus.OCR_REQUIRED));
                return;
            }
            if (ocrResult.status() != OcrResult.Status.AVAILABLE) {
                throw new OcrProcessingException(
                        ocrResult.safeErrorCode() == null
                                ? "OCR_PROCESSING_FAILED"
                                : ocrResult.safeErrorCode(),
                        "OCR could not process the requested pages.",
                        true);
            }
            pagesProcessedWithOcr = ocrResult.pages().size();
            parsed = appendOcrText(version, parsed, ocrResult.pages());
        }

        List<ExtractionChunk> chunks = extractionChunker.chunk(
                parsed.fragments(), processingProperties.getExtractionChunkCharacters());
        int parsedPages = directTextPages + pagesProcessedWithOcr;
        Map<String, Integer> rejectionReasons = new LinkedHashMap<>();
        List<ValidatedFact> validFacts = new ArrayList<>();
        List<FactValidationFailure> failures = new ArrayList<>();
        Map<String, Integer> uniqueFacts = new LinkedHashMap<>();
        int factsGenerated = 0;
        int failedChunks = 0;
        int processedChunks = 0;
        FactExtractionResult extraction = new FactExtractionResult(
                "NONE", "none", FACT_SCHEMA_VERSION, "AI", "financial-facts-v2", List.of());
        DocumentProcessingMetrics metrics = new DocumentProcessingMetrics(
                totalPages,
                parsedPages,
                pagesWithoutText,
                pagesProcessedWithOcr,
                chunks.size(),
                0,
                0,
                0,
                0,
                0,
                "{}");
        persistMetrics(claimed, metrics);
        for (ExtractionChunk chunk : chunks) {
            try {
                FactExtractionResult chunkResult = extractChunkWithRetry(
                        chunk, FACT_SCHEMA_VERSION);
                if (chunkResult == null
                        || chunkResult.candidates().size() > processingProperties.getMaxFragments()) {
                    throw new FactExtractionException(
                            "INVALID_EXTRACTOR_RESPONSE",
                            "The fact extractor returned more facts than the configured processing limit.",
                            false);
                }
                extraction = chunkResult;
                processedChunks++;
                factsGenerated += chunkResult.candidates().size();
                FactValidationResult chunkValidation = factSchemaValidator.validate(
                        chunkResult, FACT_SCHEMA_VERSION, chunk.fragments());
                chunkValidation.failures().forEach(failure -> {
                    failures.add(failure);
                    rejectionReasons.merge(failure.errorCode(), 1, Integer::sum);
                });
                for (ValidatedFact fact : chunkValidation.validFacts()) {
                    String deduplicationKey = deduplicationKey(fact);
                    Integer existingIndex = uniqueFacts.putIfAbsent(deduplicationKey, validFacts.size());
                    if (existingIndex == null) {
                        validFacts.add(fact);
                    } else {
                        ValidatedFact existing = validFacts.get(existingIndex);
                        List<FactEvidence> mergedEvidence = new ArrayList<>(existing.evidence());
                        for (FactEvidence evidence : fact.evidence()) {
                            if (!mergedEvidence.contains(evidence)) {
                                mergedEvidence.add(evidence);
                            }
                        }
                        validFacts.set(existingIndex, new ValidatedFact(
                                existing.candidate(),
                                existing.sourceFragmentId(),
                                existing.periodStart(),
                                existing.periodEnd(),
                                mergedEvidence));
                    }
                }
            } catch (FactExtractionException exception) {
                failedChunks++;
                rejectionReasons.merge(exception.getErrorCode(), 1, Integer::sum);
                LOGGER.warn(
                        "Document extraction chunk failed jobId={} chunkIndex={} errorCode={}",
                        claimed.jobId(),
                        chunk.index(),
                        exception.getErrorCode());
            } catch (RuntimeException exception) {
                failedChunks++;
                rejectionReasons.merge("CHUNK_PROCESSING_FAILED", 1, Integer::sum);
                LOGGER.warn(
                        "Document extraction chunk failed jobId={} chunkIndex={} errorCode=CHUNK_PROCESSING_FAILED",
                        claimed.jobId(),
                        chunk.index(),
                        exception);
            }
            metrics = new DocumentProcessingMetrics(
                    totalPages,
                    parsedPages,
                    pagesWithoutText,
                    pagesProcessedWithOcr,
                    chunks.size(),
                    processedChunks,
                    failedChunks,
                    factsGenerated,
                    validFacts.size(),
                    failures.size(),
                    rejectionReasonsJson(rejectionReasons));
            persistMetrics(claimed, metrics);
        }
        FactValidationResult validationResult = new FactValidationResult(validFacts, failures);
        DocumentProcessingStatus finalStatus;
        if (failedChunks > 0) {
            finalStatus = DocumentProcessingStatus.PARTIAL;
        } else if (validationResult.validFacts().isEmpty() && !validationResult.failures().isEmpty()) {
            finalStatus = DocumentProcessingStatus.FAILED;
        } else if (!validationResult.validFacts().isEmpty()) {
            finalStatus = DocumentProcessingStatus.REVIEW_REQUIRED;
        } else {
            finalStatus = DocumentProcessingStatus.COMPLETED;
        }
        finalizer.complete(
                claimed,
                new ProcessingArtifacts(parsed, extraction, validationResult, finalStatus));
    }

    private FactExtractionResult extractChunkWithRetry(ExtractionChunk chunk, String schemaVersion) {
        FactExtractionException lastFailure = null;
        for (int attempt = 1; attempt <= processingProperties.getExtractionChunkRetryAttempts(); attempt++) {
            try {
                return factExtractor.extract(new FactExtractionRequest(schemaVersion, chunk.fragments()));
            } catch (FactExtractionException exception) {
                lastFailure = exception;
                if (!exception.isRetryable() || attempt == processingProperties.getExtractionChunkRetryAttempts()) {
                    throw exception;
                }
                long delay = Math.min(
                        processingProperties.getExtractionRetryBaseDelayMs() * (1L << (attempt - 1)),
                        30000);
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new FactExtractionException(
                            "EXTRACTION_RETRY_INTERRUPTED",
                            "Fact extraction was interrupted while waiting to retry.",
                            true,
                            interrupted);
                }
            }
        }
        throw lastFailure;
    }

    private void persistMetrics(ClaimedDocumentJob claimed, DocumentProcessingMetrics metrics) {
        int updated = versionRepository.updateProcessingMetrics(
                claimed.organisationId(),
                claimed.documentId(),
                claimed.documentVersionId(),
                metrics.totalPages(),
                metrics.parsedPages(),
                metrics.pagesWithoutText(),
                metrics.pagesProcessedWithOcr(),
                metrics.totalChunks(),
                metrics.processedChunks(),
                metrics.failedChunks(),
                metrics.factsGenerated(),
                metrics.factsAccepted(),
                metrics.factsRejected(),
                metrics.rejectionReasonsJson());
        if (updated != 1) {
            throw new DocumentNotFoundException();
        }
    }

    private static String deduplicationKey(ValidatedFact fact) {
        var candidate = fact.candidate();
        return String.join(
                "\u001f",
                candidate.factName(),
                candidate.valueType(),
                candidate.value().toString(),
                String.valueOf(candidate.currency()),
                String.valueOf(candidate.unit()),
                String.valueOf(candidate.scale()),
                String.valueOf(candidate.periodStart()),
                String.valueOf(candidate.periodEnd()),
                String.valueOf(candidate.periodLabel()),
                String.valueOf(candidate.entityScope()));
    }

    private static String rejectionReasonsJson(Map<String, Integer> reasons) {
        return reasons.entrySet().stream()
                .map(entry -> "\"" + entry.getKey().replace("\\", "\\\\").replace("\"", "\\\"")
                        + "\":" + entry.getValue())
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static int parsePositiveInt(String value) {
        try {
            return Math.max(0, Integer.parseInt(value));
        } catch (RuntimeException exception) {
            return 0;
        }
    }

    private ParsedDocument appendOcrText(
            DocumentVersion version,
            ParsedDocument parsed,
            List<OcrResult.OcrPageText> pages) {
        List<SourceFragment> fragments = new ArrayList<>(parsed.fragments());
        Map<String, String> metadata = new HashMap<>(parsed.metadata());
        int ordinal = fragments.stream().mapToInt(SourceFragment::ordinal).max().orElse(0);
        long characterCount = fragments.stream()
                .mapToLong(fragment -> fragment.contentText().length())
                .sum();
        for (OcrResult.OcrPageText page : pages) {
            String text = page.text().strip();
            if (text.length() > processingProperties.getMaxCharactersPerFragment()) {
                throw new OcrProcessingException(
                        "OCR_OUTPUT_LIMIT_EXCEEDED",
                        "OCR output exceeds the configured per-page limit.",
                        false);
            }
            characterCount += text.length();
            ordinal++;
            if (characterCount > processingProperties.getMaxExtractedTextCharacters()
                    || ordinal > processingProperties.getMaxFragments()) {
                throw new OcrProcessingException(
                        "OCR_OUTPUT_LIMIT_EXCEEDED",
                        "OCR output exceeds the configured document processing limits.",
                        false);
            }
            String key = "ocr/page/" + page.pageNumber();
            UUID id = UUID.nameUUIDFromBytes(
                    (version.getId() + ":" + key).getBytes(StandardCharsets.UTF_8));
            fragments.add(new SourceFragment(
                    id,
                    key,
                    ordinal,
                    "PDF",
                    "text/plain",
                    text,
                    SourceAnchor.pdfPage(page.pageNumber()),
                    Map.of(
                            "pageNumber", Integer.toString(page.pageNumber()),
                            "ocr", "true")));
        }
        metadata.put("ocr", "available");
        metadata.put("ocrProcessedPages", pages.stream()
                .map(page -> Integer.toString(page.pageNumber()))
                .collect(Collectors.joining(",")));
        return new ParsedDocument(
                parsed.formatType(),
                parsed.parserName() + "+ocr",
                parsed.parserVersion(),
                String.join("\n", fragments.stream().map(SourceFragment::contentText).toList()),
                fragments,
                false,
                List.of(),
                metadata);
    }

    private byte[] readBounded(DocumentStorage.StoredObject stored, DocumentVersion version) {
        if (stored.contentLength() != version.getFileSizeBytes()) {
            throw new DocumentValidationException(
                    "The stored object size did not match the reserved document metadata.");
        }
        try (var input = stored.content()) {
            byte[] content = input.readNBytes(Math.toIntExact(uploadProperties.maxFileSizeBytes() + 1));
            if (content.length == 0
                    || content.length > uploadProperties.maxFileSizeBytes()
                    || content.length != version.getFileSizeBytes()) {
                throw new DocumentValidationException(
                        "The stored object is empty or exceeds its reserved size.");
            }
            return content;
        } catch (IOException exception) {
            throw new StorageNotReadyException("The stored object could not be read.", exception);
        }
    }

    private void finalizeFailure(
            ClaimedDocumentJob claimed, String code, String message, boolean retryable) {
        try {
            finalizer.fail(claimed, code, message, retryable);
        } catch (IllegalStateException exception) {
            LOGGER.warn("Document processing lease was lost jobId={} errorCode={}", claimed.jobId(), code);
        }
    }
}
