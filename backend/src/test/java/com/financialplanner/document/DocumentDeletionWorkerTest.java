package com.financialplanner.document;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentDeletionWorkerTest {

    @Test
    void deletesEveryVersionBeforeFinalizing() {
        UUID organisationId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        UUID workerId = UUID.randomUUID();
        ClaimedDocumentDeletionJob claimed = new ClaimedDocumentDeletionJob(
                UUID.randomUUID(), organisationId, documentId, workerId);
        DocumentVersion latest = version(organisationId, documentId, 2);
        DocumentVersion original = version(organisationId, documentId, 1);
        DocumentDeletionJobClaimService claims = mock(DocumentDeletionJobClaimService.class);
        DocumentDeletionFinalizer finalizer = mock(DocumentDeletionFinalizer.class);
        DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
        DocumentStorage storage = mock(DocumentStorage.class);
        when(claims.claim()).thenReturn(Optional.of(claimed));
        when(versions.findAllByOrganisationIdAndDocumentIdOrderByVersionNumberDesc(
                        organisationId, documentId))
                .thenReturn(List.of(latest, original));
        when(storage.delete(any(StorageKey.class))).thenReturn(true);
        DocumentDeletionWorker worker =
                new DocumentDeletionWorker(claims, finalizer, versions, storage);

        worker.poll();

        verify(storage, times(2)).delete(any(StorageKey.class));
        verify(storage).delete(StorageKey.fromValue(latest.getStorageObjectKey()));
        verify(storage).delete(StorageKey.fromValue(original.getStorageObjectKey()));
        verify(finalizer).complete(claimed);
        verify(finalizer, never()).retry(eq(claimed), eq("STORAGE_DELETE_FAILED"));
    }

    @Test
    void storageFailureLeavesPostgresCleanupPendingAndSchedulesRetry() {
        UUID organisationId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        ClaimedDocumentDeletionJob claimed = new ClaimedDocumentDeletionJob(
                UUID.randomUUID(), organisationId, documentId, UUID.randomUUID());
        DocumentVersion version = version(organisationId, documentId, 1);
        DocumentDeletionJobClaimService claims = mock(DocumentDeletionJobClaimService.class);
        DocumentDeletionFinalizer finalizer = mock(DocumentDeletionFinalizer.class);
        DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
        DocumentStorage storage = mock(DocumentStorage.class);
        when(claims.claim()).thenReturn(Optional.of(claimed));
        when(versions.findAllByOrganisationIdAndDocumentIdOrderByVersionNumberDesc(
                        organisationId, documentId))
                .thenReturn(List.of(version));
        when(storage.delete(any(StorageKey.class))).thenReturn(false);
        DocumentDeletionWorker worker =
                new DocumentDeletionWorker(claims, finalizer, versions, storage);

        worker.poll();

        verify(finalizer).retry(claimed, "STORAGE_DELETE_FAILED");
        verify(finalizer, never()).complete(claimed);
    }

    @Test
    void storageFailureCanBeRetriedAndThenFinalized() {
        UUID organisationId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        ClaimedDocumentDeletionJob claimed = new ClaimedDocumentDeletionJob(
                UUID.randomUUID(), organisationId, documentId, UUID.randomUUID());
        DocumentVersion version = version(organisationId, documentId, 1);
        DocumentDeletionJobClaimService claims = mock(DocumentDeletionJobClaimService.class);
        DocumentDeletionFinalizer finalizer = mock(DocumentDeletionFinalizer.class);
        DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
        DocumentStorage storage = mock(DocumentStorage.class);
        when(claims.claim()).thenReturn(Optional.of(claimed), Optional.of(claimed));
        when(versions.findAllByOrganisationIdAndDocumentIdOrderByVersionNumberDesc(
                        organisationId, documentId))
                .thenReturn(List.of(version));
        when(storage.delete(any(StorageKey.class))).thenReturn(false, true);
        DocumentDeletionWorker worker =
                new DocumentDeletionWorker(claims, finalizer, versions, storage);

        worker.poll();
        worker.poll();

        verify(finalizer).retry(claimed, "STORAGE_DELETE_FAILED");
        verify(finalizer).complete(claimed);
        verify(storage, times(2)).delete(StorageKey.fromValue(version.getStorageObjectKey()));
    }

    private static DocumentVersion version(UUID organisationId, UUID documentId, int number) {
        UUID versionId = UUID.randomUUID();
        return DocumentVersion.create(
                versionId,
                organisationId,
                documentId,
                number,
                "report.pdf",
                "application/pdf",
                1,
                "company-documents",
                new StorageKey(organisationId, documentId, versionId, UUID.randomUUID()).value(),
                UUID.randomUUID(),
                "delete-test-" + UUID.randomUUID());
    }
}
