package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.financialplanner.organisation.Organisation;
import com.financialplanner.organisation.OrganisationRepository;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.util.UUID;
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
