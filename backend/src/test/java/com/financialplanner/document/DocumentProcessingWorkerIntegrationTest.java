package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.financialplanner.document.extraction.FactExtractor;
import com.financialplanner.document.extraction.FactSchemaValidator;
import com.financialplanner.document.ocr.OcrExecutionService;
import com.financialplanner.document.parser.DocumentParserRegistry;
import com.financialplanner.document.persistence.ExtractedFactRepository;
import com.financialplanner.document.persistence.FactReviewStatus;
import com.financialplanner.document.persistence.DocumentSourceFragmentRepository;
import com.financialplanner.organisation.Organisation;
import com.financialplanner.organisation.OrganisationRepository;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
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

    @MockitoBean
    private DocumentStorage storage;

    @Test
    void processesCsvPersistsTraceableFactAndCannotCreateDuplicateResults() {
        byte[] content = "Revenue,100".getBytes(StandardCharsets.UTF_8);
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
        when(storage.retrieve(any())).thenReturn(Optional.of(new DocumentStorage.StoredObject(
                "text/csv", content.length, new ByteArrayInputStream(content))));

        DocumentProcessingProperties properties = new DocumentProcessingProperties();
        properties.setEnabled(true);
        FactExtractor extractor = new MockFactExtractor();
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
    }
}
