package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.financialplanner.document.extraction.FactExtractor;
import com.financialplanner.document.extraction.ExtractionChunker;
import com.financialplanner.document.extraction.CandidateFact;
import com.financialplanner.document.extraction.FactEvidence;
import com.financialplanner.document.extraction.FactExtractionException;
import com.financialplanner.document.extraction.FactExtractionRequest;
import com.financialplanner.document.extraction.FactExtractionResult;
import com.financialplanner.document.extraction.FactSchemaValidator;
import com.financialplanner.document.ocr.OcrExecutionService;
import com.financialplanner.document.parser.DocumentParserRegistry;
import com.financialplanner.document.persistence.ExtractedFactRepository;
import com.financialplanner.document.persistence.FactReviewStatus;
import com.financialplanner.document.persistence.DocumentSourceFragmentRepository;
import com.financialplanner.document.persistence.FactSourceEvidenceRepository;
import com.financialplanner.document.persistence.FactSourceEvidence;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.financialplanner.organisation.Organisation;
import com.financialplanner.organisation.OrganisationMember;
import com.financialplanner.organisation.OrganisationMemberRepository;
import com.financialplanner.organisation.OrganisationRole;
import com.financialplanner.organisation.OrganisationRepository;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@ActiveProfiles("test")
class DocumentProcessingWorkerIntegrationTest {

    @Autowired
    private DocumentJobClaimService claimService;

    @Autowired
    private DocumentProcessingFinalizer finalizer;

    @Autowired
    private DocumentVersionRepository versionRepository;

    @Autowired
    private DocumentProcessingJobRepository jobRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private OrganisationRepository organisationRepository;

    @Autowired
    private OrganisationMemberRepository organisationMemberRepository;

    @Autowired
    private DocumentDeletionApplicationService deletionService;

    @Autowired
    private DocumentDeletionFinalizer deletionFinalizer;

    @Autowired
    private DocumentDeletionJobRepository deletionJobRepository;

    @Autowired
    private FileValidationService fileValidationService;

    @Autowired
    private DocumentUploadProperties uploadProperties;

    @Autowired
    private DocumentParserRegistry parserRegistry;

    @Autowired
    private OcrExecutionService ocrExecutionService;

    @Autowired
    private FactSchemaValidator factSchemaValidator;

    @Autowired
    private ExtractedFactRepository factRepository;

    @Autowired
    private DocumentSourceFragmentRepository fragmentRepository;

    @Autowired
    private FactSourceEvidenceRepository factSourceEvidenceRepository;

    @MockitoBean
    private DocumentStorage storage;

    @Test
    void processesCsvPersistsTraceableFactAndCannotCreateDuplicateResults() {
        byte[] content = "Revenue,123.45".getBytes(StandardCharsets.UTF_8);
        Organisation organisation =
                organisationRepository.save(Organisation.create("Processing tenant", UUID.randomUUID()));
        Document document = documentRepository.save(
                Document.create(organisation.getId(), null, "Trial balance", UUID.randomUUID()));
        UUID versionId = UUID.randomUUID();
        DocumentVersion version = DocumentVersion.create(
                versionId,
                organisation.getId(),
                document.getId(),
                1,
                "trial-balance.csv",
                "text/csv",
                content.length,
                "company-documents",
                new StorageKey(organisation.getId(), document.getId(), versionId, UUID.randomUUID()).value(),
                UUID.randomUUID(),
                "processing-test-" + UUID.randomUUID());
        version.markQueued("text/csv", "e".repeat(64));
        versionRepository.save(version);
        DocumentProcessingJob job = jobRepository.save(DocumentProcessingJob.queued(
                organisation.getId(), document.getId(), versionId, 4));
        when(storage.retrieve(any())).thenAnswer(invocation -> Optional.of(new DocumentStorage.StoredObject(
                "text/csv", content.length, new ByteArrayInputStream(content))));

        DocumentProcessingProperties properties = new DocumentProcessingProperties();
        properties.setEnabled(true);
        AtomicInteger extractionAttempts = new AtomicInteger();
        FactExtractor mockExtractor = new MockFactExtractor();
        FactExtractor extractor = request -> {
            if (extractionAttempts.incrementAndGet() == 1) {
                throw new FactExtractionException(
                        "GEMINI_RATE_LIMITED", "Temporary extraction failure.", true);
            }
            return mockExtractor.extract(request);
        };
        DocumentProcessingWorker worker = new DocumentProcessingWorker(
                claimService,
                finalizer,
                storage,
                versionRepository,
                fileValidationService,
                uploadProperties,
                retryProperties(properties),
                parserRegistry,
                ocrExecutionService,
                extractor,
                factSchemaValidator,
                new ExtractionChunker(),
                Runnable::run);

        worker.poll();
        worker.poll();

        assertThat(jobRepository.findById(job.getId()))
                .get()
                .extracting(DocumentProcessingJob::getStatus)
                .isEqualTo(DocumentProcessingJobStatus.COMPLETED);
        assertThat(versionRepository.findByOrganisationIdAndDocumentIdAndId(
                        organisation.getId(), document.getId(), versionId))
                .get()
                .extracting(DocumentVersion::getProcessingStatus)
                .isEqualTo(DocumentProcessingStatus.REVIEW_REQUIRED);
        var facts = factRepository
                .findAllByOrganisationIdAndDocumentIdAndDocumentVersionIdOrderByCreatedAtAsc(
                        organisation.getId(), document.getId(), versionId);
        assertThat(facts).singleElement().satisfies(fact -> {
            assertThat(fact.getReviewStatus()).isEqualTo(FactReviewStatus.PENDING_REVIEW);
            assertThat(fact.getOriginalValue()).isEqualTo("123.45");
            assertThat(fact.getCurrentValue()).isNull();
        });
        assertThat(fragmentRepository
                        .findAllByOrganisationIdAndDocumentVersionIdOrderByOrdinalAsc(
                                organisation.getId(), versionId))
                .hasSize(2)
                .allSatisfy(fragment -> {
                    assertThat(fragment.getFormatType()).isEqualTo("CSV");
                    assertThat(fragment.getRowNumber()).isEqualTo(1);
                });
        var metrics = versionRepository.findByOrganisationIdAndDocumentIdAndId(
                        organisation.getId(), document.getId(), versionId)
                .orElseThrow()
                .getProcessingMetrics();
        assertThat(metrics.totalChunks()).isEqualTo(1);
        assertThat(metrics.processedChunks()).isEqualTo(1);
        assertThat(metrics.factsAccepted()).isEqualTo(1);
        assertThat(extractionAttempts.get()).isEqualTo(2);
    }

    private static DocumentProcessingProperties retryProperties(DocumentProcessingProperties properties) {
        properties.setExtractionChunkRetryAttempts(2);
        properties.setExtractionRetryBaseDelayMs(1);
        return properties;
    }

    @Test
    void recordsFailedChunksAndMergesDuplicateFactsWithoutLosingEvidence() {
        byte[] content = ("Metric,Description\nRevenue,"
                        + "Revenue ".repeat(300))
                .getBytes(StandardCharsets.UTF_8);
        Organisation organisation =
                organisationRepository.save(Organisation.create("Chunk tenant", UUID.randomUUID()));
        Document document = documentRepository.save(
                Document.create(organisation.getId(), null, "Annual report", UUID.randomUUID()));
        UUID versionId = UUID.randomUUID();
        DocumentVersion version = DocumentVersion.create(
                versionId,
                organisation.getId(),
                document.getId(),
                1,
                "annual-report.csv",
                "text/csv",
                content.length,
                "company-documents",
                new StorageKey(organisation.getId(), document.getId(), versionId, UUID.randomUUID()).value(),
                UUID.randomUUID(),
                "chunk-test-" + UUID.randomUUID());
        version.markQueued("text/csv", "f".repeat(64));
        versionRepository.save(version);
        DocumentProcessingJob job = jobRepository.save(DocumentProcessingJob.queued(
                organisation.getId(), document.getId(), versionId, 4));
        when(storage.retrieve(any())).thenAnswer(invocation -> Optional.of(new DocumentStorage.StoredObject(
                "text/csv", content.length, new ByteArrayInputStream(content))));

        AtomicInteger calls = new AtomicInteger();
        FactExtractor extractor = request -> {
            if (calls.incrementAndGet() == 1) {
                throw new FactExtractionException(
                        "GEMINI_RATE_LIMITED", "Temporary extraction failure.", false);
            }
            var fragment = request.fragments().stream()
                    .filter(candidate -> candidate.contentText().contains("Revenue"))
                    .findFirst()
                    .orElse(request.fragments().get(0));
            return new FactExtractionResult(
                    "MOCK",
                    "fixture",
                    request.schemaVersion(),
                    "TEST",
                    "mock-facts-v2",
                    java.util.List.of(new CandidateFact(
                            "revenue_disclosure",
                            "STRING",
                            new ObjectMapper().valueToTree("Revenue"),
                            null,
                            null,
                            null,
                            null,
                            null,
                            "FY2025",
                            "Group",
                            "FINANCIAL_PERFORMANCE",
                            "REPORTED",
                            fragment.id().toString(),
                            fragment.contentText(),
                            0.9)));
        };
        DocumentProcessingProperties properties = new DocumentProcessingProperties();
        properties.setEnabled(true);
        properties.setExtractionChunkCharacters(1000);
        properties.setExtractionChunkRetryAttempts(1);
        DocumentProcessingWorker worker = new DocumentProcessingWorker(
                claimService,
                finalizer,
                storage,
                versionRepository,
                fileValidationService,
                uploadProperties,
                properties,
                parserRegistry,
                ocrExecutionService,
                extractor,
                factSchemaValidator,
                new ExtractionChunker(),
                Runnable::run);

        worker.poll();

        assertThat(jobRepository.findById(job.getId()))
                .get()
                .extracting(DocumentProcessingJob::getStatus)
                .isEqualTo(DocumentProcessingJobStatus.COMPLETED);
        var persistedVersion = versionRepository.findByOrganisationIdAndDocumentIdAndId(
                organisation.getId(), document.getId(), versionId).orElseThrow();
        assertThat(persistedVersion.getProcessingStatus()).isEqualTo(DocumentProcessingStatus.PARTIAL);
        var metrics = persistedVersion.getProcessingMetrics();
        assertThat(metrics.totalChunks()).isGreaterThan(1);
        assertThat(metrics.failedChunks()).isEqualTo(1);
        assertThat(metrics.processedChunks()).isEqualTo(metrics.totalChunks() - 1);
        assertThat(metrics.factsGenerated()).isEqualTo(metrics.processedChunks());
        assertThat(metrics.factsAccepted()).isEqualTo(1);
        assertThat(metrics.rejectionReasonsJson()).contains("GEMINI_RATE_LIMITED");
        var facts = factRepository
                .findAllByOrganisationIdAndDocumentIdAndDocumentVersionIdOrderByCreatedAtAsc(
                        organisation.getId(), document.getId(), versionId);
        assertThat(facts).hasSize(1);
        var evidenceBeforeRetry = factSourceEvidenceRepository
                        .findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
                                organisation.getId(), versionId, facts.get(0).getId());
        assertThat(evidenceBeforeRetry).isNotEmpty();

        var reprocessVersion = versionRepository.findByOrganisationIdAndDocumentIdAndId(
                organisation.getId(), document.getId(), versionId).orElseThrow();
        reprocessVersion.queueForReprocessing();
        versionRepository.save(reprocessVersion);
        var reprocessJob = jobRepository.findById(job.getId()).orElseThrow();
        reprocessJob.queueAgain(4);
        jobRepository.save(reprocessJob);
        worker.poll();

        assertThat(factRepository
                        .findAllByOrganisationIdAndDocumentIdAndDocumentVersionIdOrderByCreatedAtAsc(
                                organisation.getId(), document.getId(), versionId))
                .hasSize(1);
        assertThat(fragmentRepository
                        .findAllByOrganisationIdAndDocumentVersionIdOrderByOrdinalAsc(
                                organisation.getId(), versionId))
                .hasSize(4);
        var evidenceAfterReplay = factSourceEvidenceRepository
                        .findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
                                organisation.getId(), versionId, facts.get(0).getId());
        assertThat(evidenceAfterReplay).hasSizeGreaterThan(evidenceBeforeRetry.size());

        var repeatVersion = versionRepository.findByOrganisationIdAndDocumentIdAndId(
                organisation.getId(), document.getId(), versionId).orElseThrow();
        repeatVersion.queueForReprocessing();
        versionRepository.save(repeatVersion);
        var repeatJob = jobRepository.findById(job.getId()).orElseThrow();
        repeatJob.queueAgain(4);
        jobRepository.save(repeatJob);
        worker.poll();

        assertThat(factSourceEvidenceRepository
                        .findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
                                organisation.getId(), versionId, facts.get(0).getId()))
                .hasSize(evidenceAfterReplay.size());
    }

    @Test
    void deletionRemovesExtractedEvidenceTransactionallyAndRetainsOtherDocuments() {
        byte[] content = "Revenue,123.45".getBytes(StandardCharsets.UTF_8);
        UUID userId = UUID.randomUUID();
        Organisation organisation =
                organisationRepository.save(Organisation.create("Deletion tenant", userId));
        organisationMemberRepository.save(
                OrganisationMember.join(organisation.getId(), userId, OrganisationRole.OWNER));
        Document document = documentRepository.save(
                Document.create(organisation.getId(), null, "Report to delete", userId));
        Document survivor = documentRepository.save(
                Document.create(organisation.getId(), null, "Unrelated report", userId));
        UUID versionId = UUID.randomUUID();
        DocumentVersion version = DocumentVersion.create(
                versionId,
                organisation.getId(),
                document.getId(),
                1,
                "report.csv",
                "text/csv",
                content.length,
                "company-documents",
                new StorageKey(organisation.getId(), document.getId(), versionId, UUID.randomUUID()).value(),
                userId,
                "delete-test-" + UUID.randomUUID());
        version.markQueued("text/csv", "d".repeat(64));
        versionRepository.save(version);
        UUID duplicateVersionId = UUID.randomUUID();
        DocumentVersion duplicateVersion = DocumentVersion.create(
                duplicateVersionId,
                organisation.getId(),
                document.getId(),
                2,
                "report-copy.csv",
                "text/csv",
                content.length,
                "company-documents",
                new StorageKey(
                                organisation.getId(),
                                document.getId(),
                                duplicateVersionId,
                                UUID.randomUUID())
                        .value(),
                userId,
                "delete-test-duplicate-" + UUID.randomUUID());
        duplicateVersion.markDuplicate("text/csv", "d".repeat(64), versionId);
        versionRepository.save(duplicateVersion);
        DocumentProcessingJob ingestionJob = jobRepository.save(DocumentProcessingJob.queued(
                organisation.getId(), document.getId(), versionId, 4));
        when(storage.retrieve(any())).thenAnswer(invocation -> Optional.of(new DocumentStorage.StoredObject(
                "text/csv", content.length, new ByteArrayInputStream(content))));

        DocumentProcessingProperties processingProperties = new DocumentProcessingProperties();
        processingProperties.setEnabled(true);
        DocumentProcessingWorker processingWorker = new DocumentProcessingWorker(
                claimService,
                finalizer,
                storage,
                versionRepository,
                fileValidationService,
                uploadProperties,
                processingProperties,
                parserRegistry,
                ocrExecutionService,
                new MockFactExtractor(),
                factSchemaValidator,
                new ExtractionChunker(),
                Runnable::run);
        processingWorker.poll();

        var extractedFacts = factRepository
                        .findAllByOrganisationIdAndDocumentIdAndDocumentVersionIdOrderByCreatedAtAsc(
                                organisation.getId(), document.getId(), versionId);
        assertThat(extractedFacts).hasSize(1);
        UUID extractedFactId = extractedFacts.get(0).getId();
        var sourceFragments = fragmentRepository
                        .findAllByOrganisationIdAndDocumentVersionIdOrderByOrdinalAsc(
                                organisation.getId(), versionId);
        assertThat(sourceFragments).isNotEmpty();
        factSourceEvidenceRepository.saveAll(List.of(new FactSourceEvidence(
                UUID.randomUUID(),
                organisation.getId(),
                versionId,
                extractedFactId,
                new FactEvidence(
                        sourceFragments.get(0).getId(),
                        sourceFragments.get(0).getContentText()),
                java.time.Instant.now())));
        assertThat(factSourceEvidenceRepository
                        .findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
                                organisation.getId(), versionId, extractedFactId))
                .isNotEmpty();
        assertThat(jobRepository.findById(ingestionJob.getId()))
                .get()
                .extracting(DocumentProcessingJob::getStatus)
                .isEqualTo(DocumentProcessingJobStatus.COMPLETED);

        DocumentDeletionResponse response = deletionService.requestDeletion(document.getId(), userId);
        assertThat(response.lifecycleStatus()).isEqualTo(DocumentLifecycleStatus.DELETION_PENDING);
        DocumentDeletionJob deletionJob = deletionJobRepository
                .findByOrganisationIdAndDocumentId(organisation.getId(), document.getId())
                .orElseThrow();
        UUID failedWorkerId = UUID.randomUUID();
        deletionJob.claim(failedWorkerId, java.time.Instant.now(), 120);
        deletionJobRepository.save(deletionJob);
        ClaimedDocumentDeletionJob failedAttempt = new ClaimedDocumentDeletionJob(
                deletionJob.getId(), organisation.getId(), document.getId(), failedWorkerId);
        deletionFinalizer.retry(failedAttempt, "STORAGE_DELETE_FAILED");
        assertThat(documentRepository.findById(document.getId()))
                .get()
                .extracting(Document::getDeletionErrorCode)
                .isEqualTo("STORAGE_DELETE_FAILED");

        assertThat(deletionService.requestDeletion(document.getId(), userId).lifecycleStatus())
                .isEqualTo(DocumentLifecycleStatus.DELETION_PENDING);
        deletionJob = deletionJobRepository
                .findByOrganisationIdAndDocumentId(organisation.getId(), document.getId())
                .orElseThrow();
        assertThat(deletionJob.getStatus()).isEqualTo(DocumentDeletionJobStatus.QUEUED);
        UUID deletionWorkerId = UUID.randomUUID();
        deletionJob.claim(deletionWorkerId, java.time.Instant.now(), 120);
        deletionJobRepository.save(deletionJob);
        deletionFinalizer.complete(new ClaimedDocumentDeletionJob(
                deletionJob.getId(), organisation.getId(), document.getId(), deletionWorkerId));

        assertThat(documentRepository.findById(document.getId()))
                .get()
                .extracting(Document::getLifecycleStatus)
                .isEqualTo(DocumentLifecycleStatus.DELETED);
        assertThat(versionRepository.findByOrganisationIdAndDocumentIdAndId(
                        organisation.getId(), document.getId(), versionId))
                .isEmpty();
        assertThat(versionRepository.findByOrganisationIdAndDocumentIdAndId(
                        organisation.getId(), document.getId(), duplicateVersionId))
                .isEmpty();
        assertThat(factRepository
                        .findAllByOrganisationIdAndDocumentIdAndDocumentVersionIdOrderByCreatedAtAsc(
                                organisation.getId(), document.getId(), versionId))
                .isEmpty();
        assertThat(fragmentRepository
                        .findAllByOrganisationIdAndDocumentVersionIdOrderByOrdinalAsc(
                                organisation.getId(), versionId))
                .isEmpty();
        assertThat(factSourceEvidenceRepository
                        .findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
                                organisation.getId(), versionId, extractedFactId))
                .isEmpty();
        assertThat(jobRepository.findById(ingestionJob.getId())).isEmpty();
        assertThat(documentRepository.findById(survivor.getId())).isPresent();
        assertThat(deletionJobRepository.findByOrganisationIdAndDocumentId(
                        organisation.getId(), document.getId()))
                .get()
                .extracting(DocumentDeletionJob::getStatus)
                .isEqualTo(DocumentDeletionJobStatus.COMPLETED);
    }
}
