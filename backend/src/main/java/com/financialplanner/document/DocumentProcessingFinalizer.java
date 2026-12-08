package com.financialplanner.document;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.financialplanner.document.extraction.FactValidationResult;
import com.financialplanner.document.parser.ParsedDocument;
import com.financialplanner.document.parser.SourceAnchorValidator;
import com.financialplanner.document.parser.SourceFragment;
import com.financialplanner.document.persistence.DocumentContent;
import com.financialplanner.document.persistence.DocumentContentRepository;
import com.financialplanner.document.persistence.DocumentParseRun;
import com.financialplanner.document.persistence.DocumentParseRunRepository;
import com.financialplanner.document.persistence.DocumentSourceFragment;
import com.financialplanner.document.persistence.DocumentSourceFragmentRepository;
import com.financialplanner.document.persistence.ExtractedFact;
import com.financialplanner.document.persistence.ExtractedFactRepository;
import com.financialplanner.document.persistence.FactExtractionRun;
import com.financialplanner.document.persistence.FactExtractionRunRepository;
import com.financialplanner.document.persistence.FactExtractionValidationFailure;
import com.financialplanner.document.persistence.FactExtractionValidationFailureRepository;
import com.financialplanner.workflow.WorkflowDocumentStageUpdater;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DocumentProcessingFinalizer {

    private static final String FACT_SCHEMA_VERSION = "fact-schema-v1";

    private final DocumentProcessingJobRepository jobRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentRepository documentRepository;
    private final DocumentParseRunRepository parseRunRepository;
    private final DocumentContentRepository contentRepository;
    private final DocumentSourceFragmentRepository fragmentRepository;
    private final FactExtractionRunRepository extractionRunRepository;
    private final ExtractedFactRepository factRepository;
    private final FactExtractionValidationFailureRepository validationFailureRepository;
    private final WorkflowDocumentStageUpdater workflowUpdater;
    private final SourceAnchorValidator anchorValidator;
    private final ObjectMapper objectMapper;
    private final EntityManager entityManager;
    private final DocumentJobClaimService claimService;

    public DocumentProcessingFinalizer(
            DocumentProcessingJobRepository jobRepository,
            DocumentVersionRepository versionRepository,
            DocumentRepository documentRepository,
            DocumentParseRunRepository parseRunRepository,
            DocumentContentRepository contentRepository,
            DocumentSourceFragmentRepository fragmentRepository,
            FactExtractionRunRepository extractionRunRepository,
            ExtractedFactRepository factRepository,
            FactExtractionValidationFailureRepository validationFailureRepository,
            WorkflowDocumentStageUpdater workflowUpdater,
            SourceAnchorValidator anchorValidator,
            ObjectMapper objectMapper,
            EntityManager entityManager,
            DocumentJobClaimService claimService) {
        this.jobRepository = jobRepository;
        this.versionRepository = versionRepository;
        this.documentRepository = documentRepository;
        this.parseRunRepository = parseRunRepository;
        this.contentRepository = contentRepository;
        this.fragmentRepository = fragmentRepository;
        this.extractionRunRepository = extractionRunRepository;
        this.factRepository = factRepository;
        this.validationFailureRepository = validationFailureRepository;
        this.workflowUpdater = workflowUpdater;
        this.anchorValidator = anchorValidator;
        this.objectMapper = objectMapper;
        this.entityManager = entityManager;
        this.claimService = claimService;
    }

    @Transactional
    public void complete(ClaimedDocumentJob claimed, ProcessingArtifacts artifacts) {
        DocumentProcessingJob job = ownedJob(claimed);
        DocumentVersion version = scopedVersion(claimed);
        if (version.getProcessingStatus() != DocumentProcessingStatus.PROCESSING) {
            throw new IllegalStateException("The document version is no longer processing.");
        }
        ParsedDocument parsed = artifacts.parsedDocument();
        anchorValidator.validate(parsed);
        Instant now = Instant.now();
        UUID parseRunId = UUID.randomUUID();
        boolean ocrRequired = artifacts.finalStatus() == DocumentProcessingStatus.OCR_REQUIRED;
        String parseStatus = ocrRequired ? "OCR_REQUIRED" : "COMPLETED";
        DocumentParseRun parseRun = new DocumentParseRun(
                parseRunId,
                claimed.organisationId(),
                claimed.documentId(),
                claimed.documentVersionId(),
                parsed.formatType(),
                parsed.parserName(),
                parsed.parserVersion(),
                parseStatus,
                ocrRequired,
                now);
        parseRunRepository.save(parseRun);
        contentRepository.save(new DocumentContent(
                UUID.randomUUID(),
                claimed.organisationId(),
                claimed.documentVersionId(),
                parseRunId,
                parsed.canonicalText(),
                toJson(parsed.metadata()),
                now));
        List<DocumentSourceFragment> persistedFragments = parsed.fragments().stream()
                .map(fragment -> toEntity(claimed, parseRunId, fragment, now))
                .toList();
        if (!persistedFragments.isEmpty()) {
            fragmentRepository.saveAll(persistedFragments);
        }

        if (artifacts.extractionResult() != null && artifacts.validationResult() != null) {
            persistFacts(claimed, parseRunId, artifacts, now);
        }
        switch (artifacts.finalStatus()) {
            case OCR_REQUIRED -> version.markOcrRequired();
            case REVIEW_REQUIRED -> version.markReviewRequired();
            case COMPLETED -> version.markCompleted();
            case FAILED -> version.markProcessingFailed(
                    "FACT_VALIDATION_FAILED",
                    "Extracted facts did not pass the required evidence and schema checks.");
            default -> throw new IllegalArgumentException("The processing result has an invalid final status.");
        }
        versionRepository.save(version);
        Document document = documentRepository
                .findByIdAndOrganisationId(claimed.documentId(), claimed.organisationId())
                .orElseThrow(DocumentNotFoundException::new);
        document.touch();
        documentRepository.save(document);
        job.complete(claimed.workerId(), now);
        jobRepository.save(job);
        if (artifacts.finalStatus() == DocumentProcessingStatus.FAILED) {
            workflowUpdater.markFailed(claimed.organisationId(), claimed.documentId());
        } else {
            workflowUpdater.markAwaitingReview(claimed.organisationId(), claimed.documentId());
        }
        entityManager.flush();
    }

    @Transactional
    public void fail(
            ClaimedDocumentJob claimed,
            String errorCode,
            String safeMessage,
            boolean retryable) {
        DocumentProcessingJob job = ownedJob(claimed);
        DocumentVersion version = scopedVersion(claimed);
        Instant now = Instant.now();
        if ("UNSUPPORTED_DOCUMENT_FORMAT".equals(errorCode) && !retryable) {
            job.complete(claimed.workerId(), now);
            version.markUnsupported(errorCode, safeMessage);
            workflowUpdater.markFailed(claimed.organisationId(), claimed.documentId());
        } else {
            boolean retry = job.fail(
                    claimed.workerId(),
                    errorCode,
                    now,
                    Duration.ofSeconds(claimService.retryDelaySeconds(job.getAttemptCount())));
            if (retry) {
                version.markRetryQueued(errorCode, safeMessage);
            } else {
                version.markProcessingFailed(errorCode, safeMessage);
                workflowUpdater.markFailed(claimed.organisationId(), claimed.documentId());
            }
        }
        versionRepository.save(version);
        Document document = documentRepository
                .findByIdAndOrganisationId(claimed.documentId(), claimed.organisationId())
                .orElseThrow(DocumentNotFoundException::new);
        document.touch();
        documentRepository.save(document);
        jobRepository.save(job);
    }

    private void persistFacts(
            ClaimedDocumentJob claimed,
            UUID parseRunId,
            ProcessingArtifacts artifacts,
            Instant now) {
        var result = artifacts.extractionResult();
        FactValidationResult validation = artifacts.validationResult();
        String runStatus = validation.failures().isEmpty() ? "COMPLETED" : "VALIDATION_FAILED";
        UUID extractionRunId = UUID.randomUUID();
        extractionRunRepository.save(new FactExtractionRun(
                extractionRunId,
                claimed.organisationId(),
                claimed.documentId(),
                claimed.documentVersionId(),
                parseRunId,
                result.provider(),
                result.model(),
                result.schemaVersion(),
                result.pipelineVersion(),
                runStatus,
                now));

        for (var fact : validation.validFacts()) {
            factRepository.save(new ExtractedFact(
                    UUID.randomUUID(),
                    claimed.organisationId(),
                    claimed.documentId(),
                    claimed.documentVersionId(),
                    extractionRunId,
                    fact,
                    toJson(fact.candidate().value()),
                    result.extractionMethod(),
                    result.pipelineVersion(),
                    now));
        }
        if (!validation.failures().isEmpty()) {
            validationFailureRepository.saveAll(validation.failures().stream()
                    .map(failure -> new FactExtractionValidationFailure(
                            UUID.randomUUID(),
                            claimed.organisationId(),
                            claimed.documentVersionId(),
                            extractionRunId,
                            failure,
                            now))
                    .toList());
        }
    }

    private DocumentSourceFragment toEntity(
            ClaimedDocumentJob claimed, UUID parseRunId, SourceFragment fragment, Instant now) {
        return new DocumentSourceFragment(
                claimed.organisationId(),
                claimed.documentId(),
                claimed.documentVersionId(),
                parseRunId,
                fragment,
                toJson(fragment.anchor()),
                toJson(fragment.metadata()),
                sha256(fragment.contentText()),
                now);
    }

    private DocumentProcessingJob ownedJob(ClaimedDocumentJob claimed) {
        return jobRepository
                .lockOwnedJob(
                        claimed.jobId(),
                        claimed.workerId(),
                        DocumentProcessingJobStatus.PROCESSING)
                .orElseThrow(() -> new IllegalStateException(
                        "The worker no longer owns this processing job."));
    }

    private DocumentVersion scopedVersion(ClaimedDocumentJob claimed) {
        return versionRepository
                .findByOrganisationIdAndDocumentIdAndId(
                        claimed.organisationId(), claimed.documentId(), claimed.documentVersionId())
                .orElseThrow(DocumentNotFoundException::new);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Document processing metadata could not be serialized.", exception);
        }
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime.", exception);
        }
    }
}
