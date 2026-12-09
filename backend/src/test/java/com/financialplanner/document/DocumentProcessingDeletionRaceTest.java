package com.financialplanner.document;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.financialplanner.document.parser.SourceAnchorValidator;
import com.financialplanner.document.persistence.DocumentContentRepository;
import com.financialplanner.document.persistence.DocumentParseRunRepository;
import com.financialplanner.document.persistence.DocumentSourceFragmentRepository;
import com.financialplanner.document.persistence.ExtractedFactRepository;
import com.financialplanner.document.persistence.FactExtractionRunRepository;
import com.financialplanner.document.persistence.FactExtractionValidationFailureRepository;
import com.financialplanner.document.persistence.FactSourceEvidenceRepository;
import com.financialplanner.workflow.WorkflowDocumentStageUpdater;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentProcessingDeletionRaceTest {

    @Test
    void activeWorkerCannotPersistAfterDeletionHasStarted() {
        UUID organisationId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        Document document = Document.create(organisationId, null, "Report", UUID.randomUUID());
        document.beginDeletion();
        DocumentRepository documents = mock(DocumentRepository.class);
        when(documents.lockByIdAndOrganisationId(documentId, organisationId))
                .thenReturn(Optional.of(document));
        DocumentProcessingJobRepository jobs = mock(DocumentProcessingJobRepository.class);
        DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
        DocumentParseRunRepository parseRuns = mock(DocumentParseRunRepository.class);
        DocumentContentRepository contents = mock(DocumentContentRepository.class);
        DocumentSourceFragmentRepository fragments = mock(DocumentSourceFragmentRepository.class);
        FactExtractionRunRepository extractionRuns = mock(FactExtractionRunRepository.class);
        ExtractedFactRepository facts = mock(ExtractedFactRepository.class);
        FactExtractionValidationFailureRepository failures =
                mock(FactExtractionValidationFailureRepository.class);
        FactSourceEvidenceRepository evidence = mock(FactSourceEvidenceRepository.class);
        WorkflowDocumentStageUpdater workflowUpdater = mock(WorkflowDocumentStageUpdater.class);
        SourceAnchorValidator anchorValidator = mock(SourceAnchorValidator.class);
        EntityManager entityManager = mock(EntityManager.class);

        DocumentProcessingFinalizer finalizer = new DocumentProcessingFinalizer(
                jobs,
                versions,
                documents,
                parseRuns,
                contents,
                fragments,
                extractionRuns,
                facts,
                failures,
                evidence,
                workflowUpdater,
                anchorValidator,
                new ObjectMapper(),
                entityManager,
                mock(DocumentJobClaimService.class));

        finalizer.complete(
                new ClaimedDocumentJob(
                        UUID.randomUUID(),
                        organisationId,
                        documentId,
                        UUID.randomUUID(),
                        UUID.randomUUID()),
                null);

        verify(documents).lockByIdAndOrganisationId(documentId, organisationId);
        verify(documents, never()).save(any(Document.class));
        verifyNoInteractions(
                jobs,
                versions,
                parseRuns,
                contents,
                fragments,
                extractionRuns,
                facts,
                failures,
                evidence,
                workflowUpdater,
                anchorValidator,
                entityManager);
    }
}
