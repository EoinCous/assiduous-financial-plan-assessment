package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.financialplanner.organisation.OrganisationAccessDeniedException;
import com.financialplanner.organisation.OrganisationAuthorizationService;
import com.financialplanner.organisation.OrganisationMember;
import com.financialplanner.organisation.OrganisationMemberRepository;
import com.financialplanner.organisation.OrganisationRole;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentDeletionApplicationServiceTest {

    @Test
    void ownerAndAdminCanStartDeletionAndCancelQueuedProcessing() {
        for (OrganisationRole role : List.of(OrganisationRole.OWNER, OrganisationRole.ADMIN)) {
            UUID userId = UUID.randomUUID();
            UUID organisationId = UUID.randomUUID();
            Document document = Document.create(organisationId, null, "Report", userId);
            DocumentProcessingJob processingJob = DocumentProcessingJob.queued(
                    organisationId, document.getId(), UUID.randomUUID(), 3);
            DocumentDeletionJobRepository deletionJobs = mock(DocumentDeletionJobRepository.class);
            DocumentProcessingJobRepository processingJobs = mock(DocumentProcessingJobRepository.class);
            DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
            DocumentRepository documents = mock(DocumentRepository.class);
            DocumentStorage storage = mock(DocumentStorage.class);
            OrganisationMemberRepository members = mock(OrganisationMemberRepository.class);
            when(members.findByOrganisationIdAndUserId(organisationId, userId))
                    .thenReturn(Optional.of(OrganisationMember.join(organisationId, userId, role)));
            when(documents.findById(document.getId())).thenReturn(Optional.of(document));
            when(documents.lockByIdAndOrganisationId(document.getId(), organisationId))
                    .thenReturn(Optional.of(document));
            when(processingJobs.findAllByOrganisationIdAndDocumentId(organisationId, document.getId()))
                    .thenReturn(List.of(processingJob));
            when(versions.findAllByOrganisationIdAndDocumentIdOrderByVersionNumberDesc(
                            organisationId, document.getId()))
                    .thenReturn(List.of());
            when(storage.maximumSignedUploadLifetime()).thenReturn(Duration.ZERO);

            DocumentDeletionApplicationService service = new DocumentDeletionApplicationService(
                    documents,
                    versions,
                    processingJobs,
                    deletionJobs,
                    new OrganisationAuthorizationService(members),
                    storage);

            DocumentDeletionResponse response = service.requestDeletion(document.getId(), userId);

            assertThat(response.lifecycleStatus()).isEqualTo(DocumentLifecycleStatus.DELETION_PENDING);
            assertThat(document.getLifecycleStatus()).isEqualTo(DocumentLifecycleStatus.DELETION_PENDING);
            assertThat(processingJob.getStatus()).isEqualTo(DocumentProcessingJobStatus.CANCELLED);
            verify(deletionJobs).save(any(DocumentDeletionJob.class));
        }
    }

    @Test
    void analystAndViewerCannotStartDeletion() {
        for (OrganisationRole role : List.of(OrganisationRole.ANALYST, OrganisationRole.VIEWER)) {
            UUID userId = UUID.randomUUID();
            UUID organisationId = UUID.randomUUID();
            Document document = Document.create(organisationId, null, "Report", userId);
            DocumentRepository documents = mock(DocumentRepository.class);
            OrganisationMemberRepository members = mock(OrganisationMemberRepository.class);
            when(documents.findById(document.getId())).thenReturn(Optional.of(document));
            when(members.findByOrganisationIdAndUserId(organisationId, userId))
                    .thenReturn(Optional.of(OrganisationMember.join(organisationId, userId, role)));
            DocumentDeletionApplicationService service = new DocumentDeletionApplicationService(
                    documents,
                    mock(DocumentVersionRepository.class),
                    mock(DocumentProcessingJobRepository.class),
                    mock(DocumentDeletionJobRepository.class),
                    new OrganisationAuthorizationService(members),
                    mock(DocumentStorage.class));

            assertThatThrownBy(() -> service.requestDeletion(document.getId(), userId))
                    .isInstanceOf(OrganisationAccessDeniedException.class);
            assertThat(document.getLifecycleStatus()).isEqualTo(DocumentLifecycleStatus.ACTIVE);
            verify(documents, never()).lockByIdAndOrganisationId(document.getId(), organisationId);
        }
    }

    @Test
    void memberFromAnotherOrganisationCannotDeleteDocument() {
        UUID userId = UUID.randomUUID();
        UUID documentOrganisationId = UUID.randomUUID();
        Document document = Document.create(documentOrganisationId, null, "Report", UUID.randomUUID());
        DocumentRepository documents = mock(DocumentRepository.class);
        OrganisationMemberRepository members = mock(OrganisationMemberRepository.class);
        when(documents.findById(document.getId())).thenReturn(Optional.of(document));
        when(members.findByOrganisationIdAndUserId(documentOrganisationId, userId))
                .thenReturn(Optional.empty());
        DocumentDeletionApplicationService service = new DocumentDeletionApplicationService(
                documents,
                mock(DocumentVersionRepository.class),
                mock(DocumentProcessingJobRepository.class),
                mock(DocumentDeletionJobRepository.class),
                new OrganisationAuthorizationService(members),
                mock(DocumentStorage.class));

        assertThatThrownBy(() -> service.requestDeletion(document.getId(), userId))
                .isInstanceOf(OrganisationAccessDeniedException.class);
        assertThat(document.getLifecycleStatus()).isEqualTo(DocumentLifecycleStatus.ACTIVE);
        verify(documents, never()).lockByIdAndOrganisationId(document.getId(), documentOrganisationId);
    }

    @Test
    void deletedDocumentRetryReturnsDeletedWithoutQueueingStorageWork() {
        UUID userId = UUID.randomUUID();
        UUID organisationId = UUID.randomUUID();
        Document document = Document.create(organisationId, null, "Report", userId);
        document.beginDeletion();
        document.markDeleted();
        DocumentRepository documents = mock(DocumentRepository.class);
        OrganisationMemberRepository members = mock(OrganisationMemberRepository.class);
        DocumentDeletionJobRepository deletionJobs = mock(DocumentDeletionJobRepository.class);
        when(documents.findById(document.getId())).thenReturn(Optional.of(document));
        when(documents.lockByIdAndOrganisationId(document.getId(), organisationId))
                .thenReturn(Optional.of(document));
        when(members.findByOrganisationIdAndUserId(organisationId, userId))
                .thenReturn(Optional.of(OrganisationMember.join(
                        organisationId, userId, OrganisationRole.OWNER)));
        DocumentDeletionApplicationService service = new DocumentDeletionApplicationService(
                documents,
                mock(DocumentVersionRepository.class),
                mock(DocumentProcessingJobRepository.class),
                deletionJobs,
                new OrganisationAuthorizationService(members),
                mock(DocumentStorage.class));

        DocumentDeletionResponse response = service.requestDeletion(document.getId(), userId);

        assertThat(response.lifecycleStatus()).isEqualTo(DocumentLifecycleStatus.DELETED);
        verify(deletionJobs, never()).save(any(DocumentDeletionJob.class));
    }
}
