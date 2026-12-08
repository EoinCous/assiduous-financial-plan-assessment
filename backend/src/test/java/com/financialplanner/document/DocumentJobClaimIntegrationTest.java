package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.financialplanner.organisation.Organisation;
import com.financialplanner.organisation.OrganisationRepository;
import com.financialplanner.workflow.WorkflowDocumentStageUpdater;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({DocumentJobClaimService.class, DocumentProcessingProperties.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DocumentJobClaimIntegrationTest {

    @Autowired
    private DocumentJobClaimService claimService;

    @Autowired
    private OrganisationRepository organisationRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private DocumentVersionRepository versionRepository;

    @Autowired
    private DocumentProcessingJobRepository jobRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private WorkflowDocumentStageUpdater workflowUpdater;

    @Test
    void concurrentWorkersCannotClaimTheSameJob() throws Exception {
        DocumentProcessingJob job = createQueuedJob();
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            List<java.util.concurrent.Future<java.util.Optional<ClaimedDocumentJob>>> futures =
                    List.of(
                            executor.submit(() -> {
                                start.await();
                                return claimService.claim(UUID.randomUUID());
                            }),
                            executor.submit(() -> {
                                start.await();
                                return claimService.claim(UUID.randomUUID());
                            }));
            start.countDown();
            List<java.util.Optional<ClaimedDocumentJob>> claims = List.of(
                    futures.get(0).get(10, TimeUnit.SECONDS),
                    futures.get(1).get(10, TimeUnit.SECONDS));

            assertThat(claims.stream().filter(java.util.Optional::isPresent)).hasSize(1);
            assertThat(jobRepository.findById(job.getId()))
                    .get()
                    .extracting(DocumentProcessingJob::getStatus)
                    .isEqualTo(DocumentProcessingJobStatus.PROCESSING);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void recoversExpiredWorkerLeaseAndRequeuesVersion() {
        DocumentProcessingJob job = createQueuedJob();
        assertThat(claimService.claim(UUID.randomUUID())).isPresent();
        jdbcTemplate.update(
                "UPDATE document_processing_jobs SET lock_expires_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)),
                job.getId());

        assertThat(claimService.claim(UUID.randomUUID())).isEmpty();
        assertThat(jobRepository.findById(job.getId()))
                .get()
                .extracting(DocumentProcessingJob::getStatus)
                .isEqualTo(DocumentProcessingJobStatus.RETRY_WAIT);
        assertThat(versionRepository.findByOrganisationIdAndDocumentIdAndId(
                        job.getOrganisationId(), job.getDocumentId(), job.getDocumentVersionId()))
                .get()
                .extracting(DocumentVersion::getProcessingStatus)
                .isEqualTo(DocumentProcessingStatus.QUEUED);
    }

    private DocumentProcessingJob createQueuedJob() {
        Organisation organisation =
                organisationRepository.save(Organisation.create("Worker tenant", UUID.randomUUID()));
        Document document = documentRepository.save(
                Document.create(organisation.getId(), null, "Source", UUID.randomUUID()));
        UUID versionId = UUID.randomUUID();
        DocumentVersion version = DocumentVersion.create(
                versionId,
                organisation.getId(),
                document.getId(),
                1,
                "source.csv",
                "text/csv",
                3,
                "company-documents",
                new StorageKey(organisation.getId(), document.getId(), versionId, UUID.randomUUID()).value(),
                UUID.randomUUID(),
                "job-claim-" + UUID.randomUUID());
        version.markQueued("text/csv", "d".repeat(64));
        versionRepository.save(version);
        return jobRepository.save(DocumentProcessingJob.queued(
                organisation.getId(), document.getId(), versionId, 4));
    }
}
