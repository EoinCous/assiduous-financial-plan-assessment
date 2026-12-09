package com.financialplanner.document;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.financialplanner.document.extraction.FactValidationResult;
import com.financialplanner.document.extraction.ValidatedFact;
import com.financialplanner.document.parser.ParsedDocument;
import com.financialplanner.document.parser.DocumentParsingException;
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
import com.financialplanner.document.persistence.FactSourceEvidence;
import com.financialplanner.document.persistence.FactSourceEvidenceRepository;
import com.financialplanner.workflow.WorkflowDocumentStageUpdater;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final FactSourceEvidenceRepository factSourceEvidenceRepository;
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
            FactSourceEvidenceRepository factSourceEvidenceRepository,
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
        this.factSourceEvidenceRepository = factSourceEvidenceRepository;
        this.workflowUpdater = workflowUpdater;
        this.anchorValidator = anchorValidator;
        this.objectMapper = objectMapper;
        this.entityManager = entityManager;
        this.claimService = claimService;
    }

    @Transactional
    public void complete(ClaimedDocumentJob claimed, ProcessingArtifacts artifacts) {
        Document document = lockDocument(claimed);
        if (document.getLifecycleStatus() != DocumentLifecycleStatus.ACTIVE) {
            return;
        }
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
        List<DocumentSourceFragment> existingFragments = fragmentRepository
                .findAllByOrganisationIdAndDocumentVersionIdOrderByOrdinalAsc(
                        claimed.organisationId(), claimed.documentVersionId());
        Map<UUID, DocumentSourceFragment> existingById = new HashMap<>();
        existingFragments.forEach(fragment -> existingById.put(fragment.getId(), fragment));
        for (SourceFragment fragment : parsed.fragments()) {
            DocumentSourceFragment existing = existingById.get(fragment.id());
            if (existing != null && !existing.getContentText().equals(fragment.contentText())) {
                throw new DocumentParsingException(
                        "SOURCE_FRAGMENT_CHANGED",
                        "Reprocessing produced different source text for an immutable document version.",
                        false);
            }
        }
        boolean parsedContentUnchanged = existingFragments.size() == parsed.fragments().size()
                && parsed.fragments().stream().allMatch(fragment -> existingById.containsKey(fragment.id()));
        var priorParseRun = parseRunRepository
                .findTopByOrganisationIdAndDocumentVersionIdOrderByCreatedAtDesc(
                        claimed.organisationId(), claimed.documentVersionId());
        if (parsedContentUnchanged && priorParseRun.isPresent()) {
            parseRunId = priorParseRun.get().getId();
        } else {
            parseRunRepository.save(new DocumentParseRun(
                    parseRunId,
                    claimed.organisationId(),
                    claimed.documentId(),
                    claimed.documentVersionId(),
                    parsed.formatType(),
                    parsed.parserName(),
                    parsed.parserVersion(),
                    parseStatus,
                    ocrRequired,
                    now));
            contentRepository.save(new DocumentContent(
                    UUID.randomUUID(),
                    claimed.organisationId(),
                    claimed.documentVersionId(),
                    parseRunId,
                    parsed.canonicalText(),
                    toJson(parsed.metadata()),
                    now));
        }
        UUID activeParseRunId = parseRunId;
        List<DocumentSourceFragment> persistedFragments = parsed.fragments().stream()
                .filter(fragment -> !existingById.containsKey(fragment.id()))
                .map(fragment -> toEntity(claimed, activeParseRunId, fragment, now))
                .toList();
        if (!persistedFragments.isEmpty()) {
            fragmentRepository.saveAll(persistedFragments);
        }

        if (artifacts.extractionResult() != null && artifacts.validationResult() != null) {
            persistFacts(claimed, activeParseRunId, artifacts, now);
        }
        switch (artifacts.finalStatus()) {
            case OCR_REQUIRED -> version.markOcrRequired();
            case REVIEW_REQUIRED -> version.markReviewRequired();
            case PARTIAL -> version.markPartial();
            case COMPLETED -> version.markCompleted();
            case FAILED -> version.markProcessingFailed(
                    "FACT_VALIDATION_FAILED",
                    "Extracted facts did not pass the required evidence and schema checks.");
            default -> throw new IllegalArgumentException("The processing result has an invalid final status.");
        }
        versionRepository.save(version);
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
        Document document = lockDocument(claimed);
        if (document.getLifecycleStatus() != DocumentLifecycleStatus.ACTIVE) {
            return;
        }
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

        Map<String, ExtractedFact> existingFacts = new HashMap<>();
        factRepository.findAllByOrganisationIdAndDocumentVersionId(
                        claimed.organisationId(), claimed.documentVersionId())
                .forEach(fact -> existingFacts.put(existingFactKey(fact), fact));
        for (var fact : validation.validFacts()) {
            String factKey = candidateFactKey(fact);
            ExtractedFact existing = existingFacts.get(factKey);
            if (existing != null) {
                saveAdditionalEvidence(claimed, existing, fact, now);
                continue;
            }
            UUID factId = UUID.randomUUID();
            ExtractedFact newFact = new ExtractedFact(
                    factId,
                    claimed.organisationId(),
                    claimed.documentId(),
                    claimed.documentVersionId(),
                    extractionRunId,
                    fact,
                    toJson(fact.candidate().value()),
                    result.extractionMethod(),
                    result.pipelineVersion(),
                    now);
            factRepository.save(newFact);
            existingFacts.put(factKey, newFact);
            saveAdditionalEvidence(claimed, newFact, fact, now);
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

    private void saveAdditionalEvidence(
            ClaimedDocumentJob claimed, ExtractedFact fact, ValidatedFact validated, Instant now) {
        List<FactSourceEvidence> additionalEvidence = validated.evidence().stream()
                .filter(evidence -> !evidence.sourceFragmentId().equals(fact.getSourceFragmentId())
                        || !evidence.evidenceQuote().equals(fact.getEvidenceQuote()))
                .filter(evidence -> !factSourceEvidenceRepository
                        .existsByOrganisationIdAndDocumentVersionIdAndFactIdAndSourceFragmentIdAndEvidenceQuote(
                                claimed.organisationId(),
                                claimed.documentVersionId(),
                                fact.getId(),
                                evidence.sourceFragmentId(),
                                evidence.evidenceQuote()))
                .map(evidence -> new FactSourceEvidence(
                        UUID.randomUUID(),
                        claimed.organisationId(),
                        claimed.documentVersionId(),
                        fact.getId(),
                        evidence,
                        now))
                .toList();
        if (!additionalEvidence.isEmpty()) {
            factSourceEvidenceRepository.saveAll(additionalEvidence);
        }
    }

    private String existingFactKey(ExtractedFact fact) {
        return String.join(
                "\u001f",
                fact.getFactName(),
                fact.getValueType(),
                fact.getOriginalValue(),
                String.valueOf(fact.getCurrency()),
                String.valueOf(fact.getUnit()),
                String.valueOf(fact.getScale()),
                String.valueOf(fact.getPeriodStart()),
                String.valueOf(fact.getPeriodEnd()),
                String.valueOf(fact.getPeriodLabel()),
                String.valueOf(fact.getEntityScope()),
                fact.getCategory(),
                fact.getFactType());
    }

    private String candidateFactKey(ValidatedFact fact) {
        var candidate = fact.candidate();
        return String.join(
                "\u001f",
                candidate.factName(),
                candidate.valueType(),
                toJson(candidate.value()),
                String.valueOf(candidate.currency()),
                String.valueOf(candidate.unit()),
                String.valueOf(candidate.scale()),
                String.valueOf(fact.periodStart()),
                String.valueOf(fact.periodEnd()),
                String.valueOf(candidate.periodLabel()),
                String.valueOf(candidate.entityScope()),
                candidate.category(),
                candidate.factType());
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

    private Document lockDocument(ClaimedDocumentJob claimed) {
        return documentRepository
                .lockByIdAndOrganisationId(claimed.documentId(), claimed.organisationId())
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
