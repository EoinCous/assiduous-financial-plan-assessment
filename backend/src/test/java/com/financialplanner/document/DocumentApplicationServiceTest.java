package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.financialplanner.organisation.OrganisationAccessDeniedException;
import com.financialplanner.organisation.OrganisationAuthorizationService;
import com.financialplanner.organisation.OrganisationPermission;
import com.financialplanner.workflow.WorkflowRepository;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

class DocumentApplicationServiceTest {

    @Mock
    private DocumentStorage storage;

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private DocumentVersionRepository versionRepository;

    @Mock
    private DocumentProcessingJobRepository jobRepository;

    @Mock
    private WorkflowRepository workflowRepository;

    @Mock
    private OrganisationAuthorizationService authorizationService;

    private DocumentApplicationService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        DocumentUploadProperties uploadProperties =
                new DocumentUploadProperties(1024 * 1024, 4 * 1024 * 1024, 100, 300);
        SupabaseStorageProperties storageProperties = new SupabaseStorageProperties(
                "https://project.supabase.co",
                "server-key",
                "company-documents",
                1024 * 1024,
                java.util.List.of(
                        "application/pdf",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "text/csv",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
        service = new DocumentApplicationService(
                storage,
                documentRepository,
                versionRepository,
                jobRepository,
                workflowRepository,
                authorizationService,
                new FileValidationService(uploadProperties),
                uploadProperties,
                storageProperties,
                new DocumentProcessingProperties());
    }

    @Test
    void uploadRequiresAnalysePermissionBeforeIssuingStorageCapability() {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        doThrow(new OrganisationAccessDeniedException()).when(authorizationService)
                .requirePermission(userId, organisationId, OrganisationPermission.ANALYSE);

        assertThatThrownBy(() -> service.initiateUpload(
                        organisationId,
                        userId,
                        "upload-key-123",
                        request(null, null, "book.csv", "text/csv", 3)))
                .isInstanceOf(OrganisationAccessDeniedException.class);
        verifyNoInteractions(storage);
        verify(documentRepository, never()).save(any(Document.class));
    }

    @Test
    void uploadCapabilityUsesReservedGeneratedObjectKeyNotOriginalFilename() {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(documentRepository.save(any(Document.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(versionRepository.findMaximumVersionNumber(any(), any())).thenReturn(0);
        when(versionRepository.save(any(DocumentVersion.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(storage.createSignedUpload(any(), any(), anyLong(), any(Duration.class)))
                .thenAnswer(invocation -> {
                    StorageKey key = invocation.getArgument(0);
                    return new DocumentStorage.SignedUploadCapability(
                            key.value(), "ephemeral-signed-token", java.time.Instant.now().plusSeconds(7200));
                });

        DocumentUploadResponse response = service.initiateUpload(
                organisationId,
                userId,
                "upload-key-123",
                request(null, null, "finance report.csv", "text/csv", 3));

        assertThat(response.objectPath())
                .startsWith("organisations/" + organisationId + "/documents/" + response.documentId()
                        + "/versions/" + response.versionId() + "/")
                .doesNotContain("finance report.csv");
        assertThat(response.uploadToken()).isEqualTo("ephemeral-signed-token");
        verify(authorizationService).requirePermission(userId, organisationId, OrganisationPermission.ANALYSE);
    }

    @Test
    void repeatedUploadInitiationWithSameKeyReusesTheReservedVersion() {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Document document = Document.create(organisationId, null, "Data", userId);
        UUID versionId = UUID.randomUUID();
        DocumentVersion version = DocumentVersion.create(
                versionId,
                organisationId,
                document.getId(),
                1,
                "data.csv",
                "text/csv",
                3,
                "company-documents",
                new StorageKey(organisationId, document.getId(), versionId, UUID.randomUUID()).value(),
                userId,
                "upload-key-replay");
        when(versionRepository.findByOrganisationIdAndIdempotencyKey(organisationId, "upload-key-replay"))
                .thenReturn(Optional.of(version));
        when(documentRepository.findByIdAndOrganisationId(document.getId(), organisationId))
                .thenReturn(Optional.of(document));
        when(storage.createSignedUpload(any(), any(), anyLong(), any(Duration.class)))
                .thenReturn(new DocumentStorage.SignedUploadCapability(
                        version.getStorageObjectKey(),
                        "fresh-capability",
                        java.time.Instant.now().plusSeconds(7200)));

        DocumentUploadResponse response = service.initiateUpload(
                organisationId,
                userId,
                "upload-key-replay",
                request(null, null, "data.csv", "text/csv", 3));

        assertThat(response.documentId()).isEqualTo(document.getId());
        assertThat(response.versionId()).isEqualTo(versionId);
        assertThat(response.uploadToken()).isEqualTo("fresh-capability");
        verify(documentRepository, never()).save(any(Document.class));
    }

    @Test
    void completionHashesBytesAndRepeatedCompletionCreatesNoSecondJob() throws Exception {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        byte[] content = "a,b\n1,2".getBytes(StandardCharsets.UTF_8);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        Document document = Document.create(organisationId, null, "Data", userId);
        UUID documentId = document.getId();
        UUID versionId = UUID.randomUUID();
        DocumentVersion version = DocumentVersion.create(
                versionId,
                organisationId,
                documentId,
                1,
                "data.csv",
                "text/csv",
                content.length,
                "company-documents",
                new StorageKey(organisationId, documentId, versionId, UUID.randomUUID()).value(),
                userId,
                "upload-key-123");
        when(documentRepository.findByIdAndOrganisationId(documentId, organisationId))
                .thenReturn(Optional.of(document));
        when(versionRepository.lockByScope(organisationId, documentId, versionId))
                .thenReturn(Optional.of(version));
        when(storage.retrieve(any())).thenReturn(Optional.of(new DocumentStorage.StoredObject(
                "text/csv", content.length, new ByteArrayInputStream(content))));
        when(versionRepository.findFirstByOrganisationIdAndDocumentIdAndSha256AndIdNot(
                organisationId, documentId, hash, versionId)).thenReturn(Optional.empty());

        DocumentCompletionResponse first = service.completeUpload(organisationId, userId, documentId, versionId);
        DocumentCompletionResponse retry = service.completeUpload(organisationId, userId, documentId, versionId);

        assertThat(first.processingStatus()).isEqualTo(DocumentProcessingStatus.QUEUED);
        assertThat(first.sha256()).isEqualTo(hash);
        assertThat(retry).isEqualTo(first);
        verify(storage).retrieve(any());
        verify(jobRepository).save(any(DocumentProcessingJob.class));
    }

    @Test
    void duplicateContentDoesNotCreateAnotherProcessingJob() throws Exception {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        byte[] content = "a,b\n1,2".getBytes(StandardCharsets.UTF_8);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        Document document = Document.create(organisationId, null, "Data", userId);
        UUID documentId = document.getId();
        UUID versionId = UUID.randomUUID();
        UUID earlierVersionId = UUID.randomUUID();
        DocumentVersion version = DocumentVersion.create(
                versionId,
                organisationId,
                documentId,
                2,
                "data.csv",
                "text/csv",
                content.length,
                "company-documents",
                new StorageKey(organisationId, documentId, versionId, UUID.randomUUID()).value(),
                userId,
                "upload-key-456");
        DocumentVersion earlierVersion = DocumentVersion.create(
                earlierVersionId,
                organisationId,
                documentId,
                1,
                "data.csv",
                "text/csv",
                content.length,
                "company-documents",
                new StorageKey(organisationId, documentId, earlierVersionId, UUID.randomUUID()).value(),
                userId,
                "upload-key-123");
        earlierVersion.markQueued("text/csv", hash);
        when(documentRepository.findByIdAndOrganisationId(documentId, organisationId))
                .thenReturn(Optional.of(document));
        when(versionRepository.lockByScope(organisationId, documentId, versionId))
                .thenReturn(Optional.of(version));
        when(storage.retrieve(any())).thenReturn(Optional.of(new DocumentStorage.StoredObject(
                "text/csv", content.length, new ByteArrayInputStream(content))));
        when(versionRepository.findFirstByOrganisationIdAndDocumentIdAndSha256AndIdNot(
                organisationId, documentId, hash, versionId)).thenReturn(Optional.of(earlierVersion));

        DocumentCompletionResponse response = service.completeUpload(
                organisationId, userId, documentId, versionId);

        assertThat(response.processingStatus()).isEqualTo(DocumentProcessingStatus.DUPLICATE);
        assertThat(response.duplicateOfVersionId()).isEqualTo(earlierVersionId);
        verify(jobRepository, never()).save(any(DocumentProcessingJob.class));
    }

    @Test
    void malformedUploadedContentIsMarkedFailedAndNotQueued() {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Document document = Document.create(organisationId, null, "Data", userId);
        UUID documentId = document.getId();
        UUID versionId = UUID.randomUUID();
        byte[] invalidPdf = "not a pdf".getBytes(StandardCharsets.UTF_8);
        DocumentVersion version = DocumentVersion.create(
                versionId,
                organisationId,
                documentId,
                1,
                "source.pdf",
                "application/pdf",
                invalidPdf.length,
                "company-documents",
                new StorageKey(organisationId, documentId, versionId, UUID.randomUUID()).value(),
                userId,
                "upload-key-789");
        when(documentRepository.findByIdAndOrganisationId(documentId, organisationId))
                .thenReturn(Optional.of(document));
        when(versionRepository.lockByScope(organisationId, documentId, versionId))
                .thenReturn(Optional.of(version));
        when(storage.retrieve(any())).thenReturn(Optional.of(new DocumentStorage.StoredObject(
                "application/pdf", invalidPdf.length, new ByteArrayInputStream(invalidPdf))));

        assertThatThrownBy(() -> service.completeUpload(organisationId, userId, documentId, versionId))
                .isInstanceOf(DocumentValidationException.class);

        assertThat(version.getProcessingStatus()).isEqualTo(DocumentProcessingStatus.FAILED);
        assertThat(version.getFailureReason()).isNotBlank();
        verify(jobRepository, never()).save(any(DocumentProcessingJob.class));
    }

    @Test
    void crossOrganisationDownloadIsDeniedBeforeStorageAccess() {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        doThrow(new OrganisationAccessDeniedException()).when(authorizationService)
                .requirePermission(userId, organisationId, OrganisationPermission.VIEW);

        assertThatThrownBy(() -> service.createDownloadUrl(organisationId, userId, documentId, versionId))
                .isInstanceOf(OrganisationAccessDeniedException.class);
        verifyNoInteractions(documentRepository, versionRepository, storage);
    }

    @Test
    void reprocessRequiresAnalysePermissionBeforeReadingDocumentState() {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        doThrow(new OrganisationAccessDeniedException()).when(authorizationService)
                .requirePermission(userId, organisationId, OrganisationPermission.ANALYSE);

        assertThatThrownBy(() -> service.reprocess(organisationId, userId, documentId, versionId))
                .isInstanceOf(OrganisationAccessDeniedException.class);
        verifyNoInteractions(documentRepository, versionRepository, jobRepository);
    }

    @Test
    void reprocessQueuesTheExistingVersionAndJobWithoutCreatingANewVersion() {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Document document = Document.create(organisationId, null, "Data", userId);
        UUID versionId = UUID.randomUUID();
        DocumentVersion version = DocumentVersion.create(
                versionId,
                organisationId,
                document.getId(),
                1,
                "data.csv",
                "text/csv",
                3,
                "company-documents",
                new StorageKey(organisationId, document.getId(), versionId, UUID.randomUUID()).value(),
                userId,
                "upload-key-reprocess");
        version.markQueued("text/csv", "e".repeat(64));
        version.markProcessing();
        version.markReviewRequired();
        DocumentProcessingJob job =
                DocumentProcessingJob.queued(organisationId, document.getId(), versionId, 4);
        UUID workerId = UUID.randomUUID();
        job.claim(workerId, java.time.Instant.now(), Duration.ofMinutes(1));
        job.complete(workerId, java.time.Instant.now());
        when(documentRepository.findByIdAndOrganisationId(document.getId(), organisationId))
                .thenReturn(Optional.of(document));
        when(versionRepository.lockByScope(organisationId, document.getId(), versionId))
                .thenReturn(Optional.of(version));
        when(jobRepository.findByOrganisationIdAndDocumentVersionIdAndJobType(
                        organisationId, versionId, "DOCUMENT_INGESTION"))
                .thenReturn(Optional.of(job));

        DocumentCompletionResponse response =
                service.reprocess(organisationId, userId, document.getId(), versionId);

        assertThat(response.processingStatus()).isEqualTo(DocumentProcessingStatus.QUEUED);
        assertThat(version.getVersionNumber()).isEqualTo(1);
        assertThat(job.getStatus()).isEqualTo(DocumentProcessingJobStatus.QUEUED);
        verify(authorizationService).requirePermission(userId, organisationId, OrganisationPermission.ANALYSE);
        verify(versionRepository).save(version);
        verify(jobRepository).save(job);
    }

    private static DocumentUploadRequest request(
            UUID documentId, UUID workflowId, String filename, String mimeType, long size) {
        return new DocumentUploadRequest(documentId, workflowId, "Data", filename, mimeType, size);
    }
}
