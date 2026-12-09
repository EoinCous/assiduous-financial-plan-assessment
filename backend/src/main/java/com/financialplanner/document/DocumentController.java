package com.financialplanner.document;

import com.financialplanner.common.ApiResponse;
import com.financialplanner.common.security.AuthenticatedUserProvider;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organisations/{organisationId}/documents")
public class DocumentController {

    private final DocumentApplicationService documentService;
    private final FactReviewService factReviewService;
    private final AuthenticatedUserProvider authenticatedUserProvider;

    public DocumentController(
            DocumentApplicationService documentService,
            FactReviewService factReviewService,
            AuthenticatedUserProvider authenticatedUserProvider) {
        this.documentService = documentService;
        this.factReviewService = factReviewService;
        this.authenticatedUserProvider = authenticatedUserProvider;
    }

    @PostMapping("/upload-requests")
    public ResponseEntity<ApiResponse<DocumentUploadResponse>> initiateUpload(
            @PathVariable UUID organisationId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody DocumentUploadRequest request) {
        DocumentUploadResponse response = documentService.initiateUpload(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                idempotencyKey,
                request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
    }

    @PostMapping("/{documentId}/versions/{versionId}/complete")
    public ApiResponse<DocumentCompletionResponse> completeUpload(
            @PathVariable UUID organisationId,
            @PathVariable UUID documentId,
            @PathVariable UUID versionId) {
        return ApiResponse.success(documentService.completeUpload(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                documentId,
                versionId));
    }

    @GetMapping
    public ApiResponse<List<DocumentSummary>> listDocuments(
            @PathVariable UUID organisationId,
            @RequestParam(required = false) UUID workflowId) {
        return ApiResponse.success(documentService.listDocuments(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                workflowId));
    }

    @GetMapping("/{documentId}")
    public ApiResponse<DocumentSummary> getDocument(
            @PathVariable UUID organisationId,
            @PathVariable UUID documentId) {
        return ApiResponse.success(documentService.getDocument(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                documentId));
    }

    @GetMapping("/{documentId}/versions/{versionId}/status")
    public ApiResponse<DocumentCompletionResponse> getStatus(
            @PathVariable UUID organisationId,
            @PathVariable UUID documentId,
            @PathVariable UUID versionId) {
        return ApiResponse.success(documentService.getStatus(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                documentId,
                versionId));
    }

    @PostMapping("/{documentId}/versions/{versionId}/reprocess")
    public ApiResponse<DocumentCompletionResponse> reprocess(
            @PathVariable UUID organisationId,
            @PathVariable UUID documentId,
            @PathVariable UUID versionId) {
        return ApiResponse.success(documentService.reprocess(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                documentId,
                versionId));
    }

    @GetMapping("/{documentId}/versions/{versionId}/download")
    public ApiResponse<DownloadUrlResponse> getDownloadUrl(
            @PathVariable UUID organisationId,
            @PathVariable UUID documentId,
            @PathVariable UUID versionId) {
        String signedUrl = documentService.createDownloadUrl(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                documentId,
                versionId);
        return ApiResponse.success(new DownloadUrlResponse(signedUrl));
    }

    @GetMapping("/{documentId}/versions/{versionId}/facts")
    public ApiResponse<List<DocumentFactResponse>> listFacts(
            @PathVariable UUID organisationId,
            @PathVariable UUID documentId,
            @PathVariable UUID versionId) {
        return ApiResponse.success(factReviewService.listFacts(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                documentId,
                versionId));
    }

    @PostMapping("/{documentId}/versions/{versionId}/facts/{factId}/review")
    public ApiResponse<DocumentFactResponse> reviewFact(
            @PathVariable UUID organisationId,
            @PathVariable UUID documentId,
            @PathVariable UUID versionId,
            @PathVariable UUID factId,
            @Valid @RequestBody FactReviewRequest request) {
        return ApiResponse.success(factReviewService.review(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                documentId,
                versionId,
                factId,
                request));
    }

    @GetMapping("/{documentId}/versions/{versionId}/facts/{factId}/review-history")
    public ApiResponse<List<FactReviewHistoryResponse>> getFactReviewHistory(
            @PathVariable UUID organisationId,
            @PathVariable UUID documentId,
            @PathVariable UUID versionId,
            @PathVariable UUID factId) {
        return ApiResponse.success(factReviewService.history(
                organisationId,
                authenticatedUserProvider.getRequiredUser().id(),
                documentId,
                versionId,
                factId));
    }

    public record DownloadUrlResponse(String signedUrl) {
    }
}
