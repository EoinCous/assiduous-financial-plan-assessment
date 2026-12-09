package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.financialplanner.organisation.Organisation;
import com.financialplanner.organisation.OrganisationRepository;
import com.financialplanner.document.persistence.DocumentParseRun;
import com.financialplanner.document.persistence.DocumentParseRunRepository;
import com.financialplanner.document.persistence.DocumentSourceFragment;
import com.financialplanner.document.persistence.DocumentSourceFragmentRepository;
import com.financialplanner.document.persistence.ExtractedFact;
import com.financialplanner.document.persistence.ExtractedFactRepository;
import com.financialplanner.document.persistence.FactExtractionRun;
import com.financialplanner.document.persistence.FactExtractionRunRepository;
import com.financialplanner.document.persistence.FactReviewAction;
import com.financialplanner.document.persistence.FactReviewHistory;
import com.financialplanner.document.persistence.FactReviewHistoryRepository;
import com.financialplanner.document.extraction.CandidateFact;
import com.financialplanner.document.extraction.ValidatedFact;
import com.financialplanner.document.parser.SourceAnchor;
import com.financialplanner.document.parser.SourceFragment;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class DocumentPersistenceIntegrationTest {

    @Autowired
    private OrganisationRepository organisationRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private DocumentVersionRepository versionRepository;

    @Autowired
    private DocumentProcessingJobRepository jobRepository;

    @Autowired
    private DocumentParseRunRepository parseRunRepository;

    @Autowired
    private DocumentSourceFragmentRepository fragmentRepository;

    @Autowired
    private FactExtractionRunRepository extractionRunRepository;

    @Autowired
    private ExtractedFactRepository factRepository;

    @Autowired
    private FactReviewHistoryRepository reviewHistoryRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void persistsDocumentVersionAndFindsItOnlyWithinItsOrganisation() {
        Organisation organisation = createOrganisation("Document tenant");
        Document document = documentRepository.save(
                Document.create(organisation.getId(), null, "Trial balance", UUID.randomUUID()));
        UUID versionId = UUID.randomUUID();
        DocumentVersion version = versionRepository.save(version(
                organisation.getId(), document.getId(), versionId, 1));
        entityManager.flush();

        assertThat(documentRepository.findByIdAndOrganisationId(document.getId(), organisation.getId()))
                .isPresent();
        assertThat(documentRepository.findByIdAndOrganisationId(document.getId(), UUID.randomUUID()))
                .isEmpty();
        assertThat(versionRepository.findByOrganisationIdAndDocumentIdAndId(
                organisation.getId(), document.getId(), versionId)).isPresent();
        assertThat(versionRepository.findByOrganisationIdAndDocumentIdAndId(
                UUID.randomUUID(), document.getId(), versionId)).isEmpty();
    }

    @Test
    void databaseRejectsVersionWhoseOrganisationDoesNotOwnItsDocument() {
        Organisation owner = createOrganisation("Owner tenant");
        Organisation other = createOrganisation("Other tenant");
        Document document = documentRepository.save(
                Document.create(owner.getId(), null, "Source", UUID.randomUUID()));
        versionRepository.save(version(other.getId(), document.getId(), UUID.randomUUID(), 1));

        assertThatThrownBy(entityManager::flush)
                .hasRootCauseInstanceOf(SQLException.class);
    }

    @Test
    void databaseRejectsProcessingJobWhoseTenantDoesNotOwnItsVersion() {
        Organisation owner = createOrganisation("Job owner");
        Organisation other = createOrganisation("Other job tenant");
        Document document = documentRepository.save(
                Document.create(owner.getId(), null, "Source", UUID.randomUUID()));
        DocumentVersion version = version(owner.getId(), document.getId(), UUID.randomUUID(), 1);
        version.markQueued("text/csv", "a".repeat(64));
        versionRepository.save(version);
        jobRepository.save(DocumentProcessingJob.queued(
                other.getId(), document.getId(), version.getId(), 4));

        assertThatThrownBy(entityManager::flush)
                .hasRootCauseInstanceOf(SQLException.class);
    }

    @Test
    void factCorrectionKeepsOriginalValueAndPersistsAnAuditEvent() {
        Organisation organisation = createOrganisation("Fact tenant");
        UUID userId = UUID.randomUUID();
        Document document = documentRepository.save(
                Document.create(organisation.getId(), null, "Source", userId));
        DocumentVersion version = version(
                organisation.getId(), document.getId(), UUID.randomUUID(), 1);
        version.markQueued("text/csv", "b".repeat(64));
        version.markProcessing();
        versionRepository.save(version);
        Instant now = Instant.now();
        UUID parseRunId = UUID.randomUUID();
        parseRunRepository.save(new DocumentParseRun(
                parseRunId,
                organisation.getId(),
                document.getId(),
                version.getId(),
                "CSV",
                "commons-csv",
                "1",
                "COMPLETED",
                false,
                now));
        UUID fragmentId = UUID.randomUUID();
        SourceFragment fragment = new SourceFragment(
                fragmentId,
                "row/1/column/1",
                1,
                "CSV",
                "text/plain",
                "Revenue 100",
                SourceAnchor.csvCell(1, 1),
                Map.of("recordNumber", "1", "columnNumber", "1"));
        fragmentRepository.saveAll(List.of(new DocumentSourceFragment(
                organisation.getId(),
                document.getId(),
                version.getId(),
                parseRunId,
                fragment,
                "{\"type\":\"CSV_ROW\"}",
                "{\"recordNumber\":\"1\"}",
                "c".repeat(64),
                now)));
        UUID extractionRunId = UUID.randomUUID();
        extractionRunRepository.save(new FactExtractionRun(
                extractionRunId,
                organisation.getId(),
                document.getId(),
                version.getId(),
                parseRunId,
                "MOCK",
                "fixture",
                "fact-schema-v1",
                "mock-v1",
                "COMPLETED",
                now));
        CandidateFact candidate = new CandidateFact(
                "revenue",
                "NUMBER",
                new ObjectMapper().valueToTree(100),
                "EUR",
                "currency",
                "units",
                "2025-01-01",
                "2025-12-31",
                "FY2025",
                null,
                "FINANCIAL_PERFORMANCE",
                "REPORTED",
                fragmentId.toString(),
                "Revenue 100",
                0.9);
        ExtractedFact fact = new ExtractedFact(
                UUID.randomUUID(),
                organisation.getId(),
                document.getId(),
                version.getId(),
                extractionRunId,
                new ValidatedFact(
                        candidate, fragmentId, LocalDate.parse("2025-01-01"), LocalDate.parse("2025-12-31")),
                "100",
                "TEST",
                "mock-v1",
                now);
        factRepository.save(fact);
        UUID reviewerId = UUID.randomUUID();
        fact.review(FactReviewAction.CORRECT, "125", reviewerId, now.plusSeconds(5));
        factRepository.save(fact);
        reviewHistoryRepository.save(new FactReviewHistory(
                UUID.randomUUID(),
                organisation.getId(),
                version.getId(),
                fact.getId(),
                reviewerId,
                "ANALYST",
                FactReviewAction.CORRECT,
                "100",
                "125",
                "Corrected to the source-reported amount.",
                now.plusSeconds(5)));
        entityManager.flush();

        assertThat(fact.getOriginalValue()).isEqualTo("100");
        assertThat(fact.getCurrentValue()).isEqualTo("125");
        assertThat(fact.getReviewStatus().name()).isEqualTo("CORRECTED");
        assertThat(reviewHistoryRepository
                        .findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
                                organisation.getId(), version.getId(), fact.getId()))
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.getPreviousValue()).isEqualTo("100");
                    assertThat(event.getNewValue()).isEqualTo("125");
                    assertThat(event.getReviewerUserId()).isEqualTo(reviewerId);
                });
    }

    private Organisation createOrganisation(String name) {
        return organisationRepository.save(Organisation.create(name, UUID.randomUUID()));
    }

    private static DocumentVersion version(
            UUID organisationId, UUID documentId, UUID versionId, int versionNumber) {
        return DocumentVersion.create(
                versionId,
                organisationId,
                documentId,
                versionNumber,
                "source.csv",
                "text/csv",
                4,
                "company-documents",
                new StorageKey(organisationId, documentId, versionId, UUID.randomUUID()).value(),
                UUID.randomUUID(),
                "version-key-" + versionNumber);
    }
}
