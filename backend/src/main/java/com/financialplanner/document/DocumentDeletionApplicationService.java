package com.financialplanner.document;

import com.financialplanner.organisation.OrganisationAuthorizationService;
import com.financialplanner.organisation.OrganisationPermission;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DocumentDeletionApplicationService {

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentProcessingJobRepository processingJobRepository;
    private final DocumentDeletionJobRepository deletionJobRepository;
    private final OrganisationAuthorizationService authorizationService;
    private final DocumentStorage storage;

    public DocumentDeletionApplicationService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            DocumentProcessingJobRepository processingJobRepository,
            DocumentDeletionJobRepository deletionJobRepository,
            OrganisationAuthorizationService authorizationService,
            DocumentStorage storage) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.processingJobRepository = processingJobRepository;
        this.deletionJobRepository = deletionJobRepository;
        this.authorizationService = authorizationService;
        this.storage = storage;
    }

    @Transactional
    public DocumentDeletionResponse requestDeletion(UUID documentId, UUID userId) {
        Document visibleDocument = documentRepository.findById(documentId)
                .orElseThrow(DocumentNotFoundException::new);
        UUID organisationId = visibleDocument.getOrganisationId();
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.ADMINISTER);

        Document document = documentRepository.lockByIdAndOrganisationId(documentId, organisationId)
                .orElseThrow(DocumentNotFoundException::new);
        if (document.getLifecycleStatus() == DocumentLifecycleStatus.DELETED) {
            return response(document);
        }

        Instant now = Instant.now();
        if (document.getLifecycleStatus() == DocumentLifecycleStatus.ACTIVE) {
            document.beginDeletion();
            processingJobRepository.findAllByOrganisationIdAndDocumentId(organisationId, documentId)
                    .forEach(job -> {
                        job.cancel(now);
                        processingJobRepository.save(job);
                    });
            Instant cleanupNotBefore = cleanupNotBefore(organisationId, documentId, now);
            deletionJobRepository.save(
                    DocumentDeletionJob.queued(organisationId, documentId, cleanupNotBefore));
        } else {
            DocumentDeletionJob job = deletionJobRepository.lockByScope(organisationId, documentId)
                    .orElseGet(() -> deletionJobRepository.save(DocumentDeletionJob.queued(
                            organisationId,
                            documentId,
                            cleanupNotBefore(organisationId, documentId, now))));
            job.retryImmediately(now);
            deletionJobRepository.save(job);
        }
        documentRepository.save(document);
        return response(document);
    }

    private Instant cleanupNotBefore(UUID organisationId, UUID documentId, Instant now) {
        boolean hasOutstandingUploadCapability = versionRepository
                .findAllByOrganisationIdAndDocumentIdOrderByVersionNumberDesc(organisationId, documentId)
                .stream()
                .anyMatch(version -> version.getProcessingStatus() == DocumentProcessingStatus.UPLOAD_PENDING);
        return hasOutstandingUploadCapability
                ? now.plus(storage.maximumSignedUploadLifetime())
                : now;
    }

    private static DocumentDeletionResponse response(Document document) {
        return new DocumentDeletionResponse(
                document.getId(),
                document.getLifecycleStatus(),
                document.getDeletionErrorCode());
    }
}
