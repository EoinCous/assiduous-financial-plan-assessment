package com.financialplanner.document;

import com.financialplanner.common.ApiResponse;
import com.financialplanner.common.security.AuthenticatedUserProvider;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentDeletionController {

    private final DocumentDeletionApplicationService deletionService;
    private final AuthenticatedUserProvider authenticatedUserProvider;

    public DocumentDeletionController(
            DocumentDeletionApplicationService deletionService,
            AuthenticatedUserProvider authenticatedUserProvider) {
        this.deletionService = deletionService;
        this.authenticatedUserProvider = authenticatedUserProvider;
    }

    @DeleteMapping("/{documentId}")
    public ResponseEntity<ApiResponse<DocumentDeletionResponse>> delete(
            @PathVariable UUID documentId) {
        DocumentDeletionResponse response = deletionService.requestDeletion(
                documentId,
                authenticatedUserProvider.getRequiredUser().id());
        HttpStatus status = response.lifecycleStatus() == DocumentLifecycleStatus.DELETED
                ? HttpStatus.OK
                : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(ApiResponse.success(response));
    }
}
