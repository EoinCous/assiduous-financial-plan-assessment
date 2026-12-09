package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.financialplanner.common.security.AuthenticatedUser;
import com.financialplanner.common.security.AuthenticatedUserProvider;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class DocumentDeletionControllerTest {

    @Test
    void acceptsDeletionUsingOnlyDocumentIdAndAuthenticatedUser() {
        UUID userId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        DocumentDeletionApplicationService deletionService =
                mock(DocumentDeletionApplicationService.class);
        AuthenticatedUserProvider userProvider = mock(AuthenticatedUserProvider.class);
        when(userProvider.getRequiredUser()).thenReturn(new AuthenticatedUser(userId));
        when(deletionService.requestDeletion(documentId, userId))
                .thenReturn(new DocumentDeletionResponse(
                        documentId, DocumentLifecycleStatus.DELETION_PENDING, null));
        DocumentDeletionController controller =
                new DocumentDeletionController(deletionService, userProvider);

        var response = controller.delete(documentId);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().data().lifecycleStatus())
                .isEqualTo(DocumentLifecycleStatus.DELETION_PENDING);
        verify(deletionService).requestDeletion(documentId, userId);
    }

    @Test
    void returnsOkWhenRepeatedRequestFindsCompletedDeletion() {
        UUID userId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        DocumentDeletionApplicationService deletionService =
                mock(DocumentDeletionApplicationService.class);
        AuthenticatedUserProvider userProvider = mock(AuthenticatedUserProvider.class);
        when(userProvider.getRequiredUser()).thenReturn(new AuthenticatedUser(userId));
        when(deletionService.requestDeletion(documentId, userId))
                .thenReturn(new DocumentDeletionResponse(
                        documentId, DocumentLifecycleStatus.DELETED, null));
        DocumentDeletionController controller =
                new DocumentDeletionController(deletionService, userProvider);

        assertThat(controller.delete(documentId).getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
