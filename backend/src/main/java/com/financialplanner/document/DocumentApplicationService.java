package com.financialplanner.document;

import com.financialplanner.organisation.OrganisationAuthorizationService;
import com.financialplanner.organisation.OrganisationPermission;
import com.financialplanner.workflow.WorkflowNotFoundException;
import com.financialplanner.workflow.WorkflowRepository;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DocumentApplicationService {

    private final DocumentStorage storage;
    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentProcessingJobRepository jobRepository;
    private final WorkflowRepository workflowRepository;
    private final OrganisationAuthorizationService authorizationService;
    private final FileValidationService fileValidationService;
    private final DocumentUploadProperties uploadProperties;
    private final SupabaseStorageProperties storageProperties;
    private final DocumentProcessingProperties processingProperties;

    public DocumentApplicationService(
            DocumentStorage storage,
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            DocumentProcessingJobRepository jobRepository,
            WorkflowRepository workflowRepository,
            OrganisationAuthorizationService authorizationService,
            FileValidationService fileValidationService,
            DocumentUploadProperties uploadProperties,
            SupabaseStorageProperties storageProperties,
            DocumentProcessingProperties processingProperties) {
        this.storage = storage;
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.jobRepository = jobRepository;
        this.workflowRepository = workflowRepository;
        this.authorizationService = authorizationService;
        this.fileValidationService = fileValidationService;
        this.uploadProperties = uploadProperties;
        this.storageProperties = storageProperties;
        this.processingProperties = processingProperties;
    }

    @Transactional
    public DocumentUploadResponse initiateUpload(
            UUID organisationId,
            UUID userId,
            String idempotencyKey,
            DocumentUploadRequest request) {
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.ANALYSE);
        validateIdempotencyKey(idempotencyKey);
        String declaredMimeType = fileValidationService.validateMetadata(
                request.originalFilename(), request.declaredMimeType());
        if (request.fileSizeBytes() <= 0 || request.fileSizeBytes() > uploadProperties.maxFileSizeBytes()) {
            throw new DocumentValidationException("The file size must be within the configured upload limit.");
        }
        if (!storageProperties.allowedMimeTypes().contains(declaredMimeType)) {
            throw new DocumentValidationException("The declared content type is not enabled for Storage.");
        }

        var existing = versionRepository.findByOrganisationIdAndIdempotencyKey(organisationId, idempotencyKey);
        if (existing.isPresent()) {
            DocumentVersion version = existing.get();
            Document document = lockActiveDocument(organisationId, version.getDocumentId());
            if (!document.getDisplayName().equals(request.displayName().trim())
                    || !version.getOriginalFilename().equals(request.originalFilename())
                    || !version.getDeclaredMimeType().equals(declaredMimeType)
                    || version.getFileSizeBytes() != request.fileSizeBytes()
                    || (request.documentId() != null && !request.documentId().equals(document.getId()))
                    || (request.workflowId() != null && !request.workflowId().equals(document.getWorkflowId()))) {
                throw new DocumentConflictException(
                        "The idempotency key has already been used with different upload metadata.");
            }
            if (version.getProcessingStatus() != DocumentProcessingStatus.UPLOAD_PENDING) {
                throw new DocumentConflictException("This document version is no longer awaiting upload.");
            }
            return uploadCapability(document, version);
        }

        Document document;
        if (request.documentId() == null) {
            if (request.workflowId() != null) {
                workflowRepository.findByIdAndOrganisationId(request.workflowId(), organisationId)
                        .orElseThrow(WorkflowNotFoundException::new);
            }
            document = documentRepository.save(Document.create(
                    organisationId,
                    request.workflowId(),
                    request.displayName(),
                    userId));
        } else {
            document = lockActiveDocument(organisationId, request.documentId());
            if (!document.getDisplayName().equals(request.displayName().trim())) {
                throw new DocumentConflictException("The display name does not match the existing document.");
            }
            if (request.workflowId() != null && !request.workflowId().equals(document.getWorkflowId())) {
                throw new DocumentConflictException("The requested workflow does not match the document.");
            }
        }

        UUID versionId = UUID.randomUUID();
        StorageKey key = new StorageKey(organisationId, document.getId(), versionId, UUID.randomUUID());
        int versionNumber = versionRepository.findMaximumVersionNumber(organisationId, document.getId()) + 1;
        DocumentVersion version = versionRepository.save(DocumentVersion.create(
                versionId,
                organisationId,
                document.getId(),
                versionNumber,
                request.originalFilename(),
                declaredMimeType,
                request.fileSizeBytes(),
                storageProperties.bucket(),
                key.value(),
                userId,
                idempotencyKey));
        document.touch();
        documentRepository.save(document);
        return uploadCapability(document, version);
    }

    @Transactional(noRollbackFor = DocumentValidationException.class)
    public DocumentCompletionResponse completeUpload(
            UUID organisationId,
            UUID userId,
            UUID documentId,
            UUID versionId) {
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.ANALYSE);
        Document document = documentRepository.lockByIdAndOrganisationId(documentId, organisationId)
                .orElseThrow(DocumentNotFoundException::new);
        requireActive(document);
        DocumentVersion version = versionRepository.lockByScope(organisationId, documentId, versionId)
                .orElseThrow(DocumentNotFoundException::new);
        if (version.getProcessingStatus() != DocumentProcessingStatus.UPLOAD_PENDING) {
            return DocumentCompletionResponse.from(version);
        }

        try {
            StorageKey key = storageKey(version);
            DocumentStorage.StoredObject stored = storage.retrieve(key)
                    .orElseThrow(() -> new StorageNotReadyException(
                            "The uploaded object was not found in Storage. Upload it before confirming completion."));
            byte[] content = readBounded(stored.content());
            if (stored.contentLength() != version.getFileSizeBytes()
                    || content.length != version.getFileSizeBytes()) {
                throw new DocumentValidationException("The uploaded file size did not match the reserved metadata.");
            }
            FileValidationService.ValidationResult validation = fileValidationService.validate(
                    version.getOriginalFilename(), version.getDeclaredMimeType(), content);
            if (stored.contentType() != null
                    && !stored.contentType().split(";", 2)[0].trim().equalsIgnoreCase(validation.detectedMimeType())) {
                throw new DocumentValidationException(
                        "The uploaded object content type does not match its file contents.");
            }

            String hash = sha256(content);
            var duplicate = versionRepository.findFirstByOrganisationIdAndDocumentIdAndSha256AndIdNot(
                    organisationId, documentId, hash, versionId);
            if (duplicate.isPresent()) {
                version.markDuplicate(
                        validation.detectedMimeType(), hash, duplicate.get().getId());
                versionRepository.save(version);
                document.touch();
                documentRepository.save(document);
                return DocumentCompletionResponse.from(version);
            }
            version.markQueued(validation.detectedMimeType(), hash);
            versionRepository.save(version);
            jobRepository.save(DocumentProcessingJob.queued(
                    organisationId,
                    documentId,
                    versionId,
                    processingProperties.getMaxAttempts()));
            document.touch();
            documentRepository.save(document);
            return DocumentCompletionResponse.from(version);
        } catch (DocumentValidationException exception) {
            version.markFailed(exception.getMessage());
            versionRepository.save(version);
            document.touch();
            documentRepository.save(document);
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public List<DocumentSummary> listDocuments(UUID organisationId, UUID userId, UUID workflowId) {
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.VIEW);
        List<Document> documents = workflowId == null
                ? documentRepository.findAllByOrganisationIdAndLifecycleStatusNotOrderByUpdatedAtDesc(
                        organisationId, DocumentLifecycleStatus.DELETED)
                : documentRepository.findAllByOrganisationIdAndWorkflowIdAndLifecycleStatusNotOrderByUpdatedAtDesc(
                        organisationId, workflowId, DocumentLifecycleStatus.DELETED);
        Map<UUID, List<DocumentVersion>> versionsByDocument = versionRepository
                .findAllByOrganisationIdAndDocumentIdInOrderByVersionNumberDesc(
                        organisationId, documents.stream().map(Document::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(DocumentVersion::getDocumentId));
        return documents.stream()
                .map(document -> DocumentSummary.from(
                        document, versionsByDocument.getOrDefault(document.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public DocumentSummary getDocument(UUID organisationId, UUID userId, UUID documentId) {
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.VIEW);
        Document document = getDocument(organisationId, documentId);
        return DocumentSummary.from(
                document,
                versionRepository.findAllByOrganisationIdAndDocumentIdOrderByVersionNumberDesc(
                        organisationId, documentId));
    }

    @Transactional(readOnly = true)
    public DocumentCompletionResponse getStatus(
            UUID organisationId, UUID userId, UUID documentId, UUID versionId) {
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.VIEW);
        getDocument(organisationId, documentId);
        DocumentVersion version = versionRepository
                .findByOrganisationIdAndDocumentIdAndId(organisationId, documentId, versionId)
                .orElseThrow(DocumentNotFoundException::new);
        return DocumentCompletionResponse.from(version);
    }

    @Transactional
    public DocumentCompletionResponse reprocess(
            UUID organisationId, UUID userId, UUID documentId, UUID versionId) {
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.ANALYSE);
        Document document = documentRepository.lockByIdAndOrganisationId(documentId, organisationId)
                .orElseThrow(DocumentNotFoundException::new);
        requireActive(document);
        DocumentVersion version = versionRepository.lockByScope(organisationId, documentId, versionId)
                .orElseThrow(DocumentNotFoundException::new);
        if (version.getProcessingStatus() != DocumentProcessingStatus.REVIEW_REQUIRED
                && version.getProcessingStatus() != DocumentProcessingStatus.PARTIAL
                && version.getProcessingStatus() != DocumentProcessingStatus.COMPLETED
                && version.getProcessingStatus() != DocumentProcessingStatus.FAILED
                && version.getProcessingStatus() != DocumentProcessingStatus.OCR_REQUIRED) {
            throw new DocumentConflictException("This document version cannot be reprocessed in its current state.");
        }
        DocumentProcessingJob job = jobRepository
                .findByOrganisationIdAndDocumentVersionIdAndJobType(
                        organisationId, versionId, "DOCUMENT_INGESTION")
                .orElseThrow(DocumentNotFoundException::new);
        try {
            job.queueAgain(processingProperties.getMaxAttempts());
            version.queueForReprocessing();
        } catch (IllegalStateException exception) {
            throw new DocumentConflictException("This document version is already being processed.");
        }
        jobRepository.save(job);
        versionRepository.save(version);
        document.touch();
        documentRepository.save(document);
        return DocumentCompletionResponse.from(version);
    }

    @Transactional(readOnly = true)
    public String createDownloadUrl(
            UUID organisationId, UUID userId, UUID documentId, UUID versionId) {
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.VIEW);
        Document document = getDocument(organisationId, documentId);
        requireActive(document);
        DocumentVersion version = versionRepository
                .findByOrganisationIdAndDocumentIdAndId(organisationId, documentId, versionId)
                .orElseThrow(DocumentNotFoundException::new);
        if (version.getProcessingStatus() == DocumentProcessingStatus.UPLOAD_PENDING) {
            throw new DocumentConflictException("The file is not available until upload completion.");
        }
        return storage.temporaryDownloadUrl(
                        storageKey(version),
                        Duration.ofSeconds(uploadProperties.signedUrlExpirySeconds()))
                .orElseThrow(() -> new StorageNotReadyException(
                        "The configured Storage adapter does not support signed downloads."))
                .toString();
    }

    private DocumentUploadResponse uploadCapability(Document document, DocumentVersion version) {
        StorageKey key = storageKey(version);
        DocumentStorage.SignedUploadCapability capability = storage.createSignedUpload(
                key,
                version.getDeclaredMimeType(),
                version.getFileSizeBytes(),
                Duration.ofSeconds(uploadProperties.signedUrlExpirySeconds()));
        return new DocumentUploadResponse(
                document.getId(),
                version.getId(),
                version.getVersionNumber(),
                capability.objectPath(),
                capability.token(),
                capability.expiresAt(),
                version.getProcessingStatus());
    }

    private Document getDocument(UUID organisationId, UUID documentId) {
        return documentRepository.findByIdAndOrganisationId(documentId, organisationId)
                .filter(document -> document.getLifecycleStatus() != DocumentLifecycleStatus.DELETED)
                .orElseThrow(DocumentNotFoundException::new);
    }

    private Document lockActiveDocument(UUID organisationId, UUID documentId) {
        Document document = documentRepository.lockByIdAndOrganisationId(documentId, organisationId)
                .orElseThrow(DocumentNotFoundException::new);
        requireActive(document);
        return document;
    }

    private static void requireActive(Document document) {
        if (document.getLifecycleStatus() != DocumentLifecycleStatus.ACTIVE) {
            throw new DocumentConflictException("The document is pending deletion and cannot be changed.");
        }
    }

    private static StorageKey storageKey(DocumentVersion version) {
        StorageKey key = StorageKey.fromValue(version.getStorageObjectKey());
        if (!key.organisationId().equals(version.getOrganisationId())
                || !key.documentId().equals(version.getDocumentId())
                || !key.versionId().equals(version.getId())) {
            throw new StorageNotReadyException("The stored object key does not match its document metadata.");
        }
        return key;
    }

    private byte[] readBounded(InputStream input) {
        try (InputStream content = input) {
            byte[] bytes = content.readNBytes(Math.toIntExact(uploadProperties.maxFileSizeBytes() + 1));
            if (bytes.length > uploadProperties.maxFileSizeBytes()) {
                throw new DocumentValidationException("The uploaded file exceeds the configured size limit.");
            }
            return bytes;
        } catch (IOException exception) {
            throw new StorageNotReadyException("Unable to read the uploaded object from Storage.", exception);
        }
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime.", exception);
        }
    }

    private static void validateIdempotencyKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) {
            throw new DocumentValidationException(
                    "A valid Idempotency-Key header (8 to 128 safe characters) is required.");
        }
    }
}
