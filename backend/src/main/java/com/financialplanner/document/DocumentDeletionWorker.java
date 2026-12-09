package com.financialplanner.document;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DocumentDeletionWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentDeletionWorker.class);

    private final DocumentDeletionJobClaimService claimService;
    private final DocumentDeletionFinalizer finalizer;
    private final DocumentVersionRepository versionRepository;
    private final DocumentStorage storage;

    public DocumentDeletionWorker(
            DocumentDeletionJobClaimService claimService,
            DocumentDeletionFinalizer finalizer,
            DocumentVersionRepository versionRepository,
            DocumentStorage storage) {
        this.claimService = claimService;
        this.finalizer = finalizer;
        this.versionRepository = versionRepository;
        this.storage = storage;
    }

    @Scheduled(fixedDelayString = "${app.document-deletion.poll-interval-ms:5000}")
    public void poll() {
        claimService.claim().ifPresent(this::process);
    }

    private void process(ClaimedDocumentDeletionJob claimed) {
        List<DocumentVersion> versions = versionRepository
                .findAllByOrganisationIdAndDocumentIdOrderByVersionNumberDesc(
                        claimed.organisationId(), claimed.documentId());
        try {
            for (DocumentVersion version : versions) {
                StorageKey key = storageKey(claimed, version);
                if (!storage.delete(key)) {
                    throw new StorageNotReadyException("Storage did not confirm object deletion.");
                }
            }
        } catch (StorageNotReadyException exception) {
            LOGGER.warn(
                    "Document storage deletion will retry documentId={} errorCode=STORAGE_DELETE_FAILED",
                    claimed.documentId());
            finalizer.retry(claimed, "STORAGE_DELETE_FAILED");
            return;
        } catch (IllegalArgumentException exception) {
            LOGGER.error(
                    "Document storage key validation failed documentId={} errorCode=INVALID_STORAGE_KEY",
                    claimed.documentId());
            finalizer.retry(claimed, "INVALID_STORAGE_KEY");
            return;
        }
        finalizer.complete(claimed);
    }

    private static StorageKey storageKey(
            ClaimedDocumentDeletionJob claimed, DocumentVersion version) {
        StorageKey key = StorageKey.fromValue(version.getStorageObjectKey());
        if (!key.organisationId().equals(claimed.organisationId())
                || !key.documentId().equals(claimed.documentId())
                || !key.versionId().equals(version.getId())
                || !version.getOrganisationId().equals(claimed.organisationId())
                || !version.getDocumentId().equals(claimed.documentId())) {
            throw new IllegalArgumentException("The stored object key is outside the deletion scope.");
        }
        return key;
    }
}
