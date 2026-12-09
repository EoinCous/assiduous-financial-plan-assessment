package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.financialplanner.document.persistence.DocumentSourceFragmentRepository;
import com.financialplanner.document.persistence.ExtractedFactRepository;
import com.financialplanner.document.persistence.FactReviewHistoryRepository;
import com.financialplanner.document.persistence.FactSourceEvidenceRepository;
import com.financialplanner.organisation.OrganisationAccessDeniedException;
import com.financialplanner.organisation.OrganisationAuthorizationService;
import com.financialplanner.organisation.OrganisationPermission;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

class FactReviewAuthorizationTest {

    @Mock
    private OrganisationAuthorizationService authorizationService;

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private DocumentVersionRepository versionRepository;

    @Mock
    private ExtractedFactRepository factRepository;

    @Mock
    private DocumentSourceFragmentRepository fragmentRepository;

    @Mock
    private FactReviewHistoryRepository historyRepository;

    @Mock
    private FactSourceEvidenceRepository factSourceEvidenceRepository;

    private FactReviewService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        service = new FactReviewService(
                authorizationService,
                documentRepository,
                versionRepository,
                factRepository,
                fragmentRepository,
                historyRepository,
                factSourceEvidenceRepository,
                new ObjectMapper());
    }

    @Test
    void crossOrganisationFactListAndReviewAreDeniedBeforeResourceQueries() {
        UUID organisationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        when(authorizationService.requirePermission(
                        userId, organisationId, OrganisationPermission.VIEW))
                .thenThrow(new OrganisationAccessDeniedException());
        when(authorizationService.requirePermission(
                        userId, organisationId, OrganisationPermission.ANALYSE))
                .thenThrow(new OrganisationAccessDeniedException());

        assertThatThrownBy(() -> service.listFacts(organisationId, userId, documentId, versionId))
                .isInstanceOf(OrganisationAccessDeniedException.class);
        assertThatThrownBy(() -> service.review(
                        organisationId,
                        userId,
                        documentId,
                        versionId,
                        UUID.randomUUID(),
                        new FactReviewRequest(
                                com.financialplanner.document.persistence.FactReviewAction.ACCEPT,
                                null,
                                null)))
                .isInstanceOf(OrganisationAccessDeniedException.class);
        verifyNoInteractions(
                documentRepository,
                versionRepository,
                factRepository,
                fragmentRepository,
                factSourceEvidenceRepository,
                historyRepository);
    }
}
