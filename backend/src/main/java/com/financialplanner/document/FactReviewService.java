package com.financialplanner.document;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.financialplanner.document.persistence.DocumentSourceFragment;
import com.financialplanner.document.persistence.DocumentSourceFragmentRepository;
import com.financialplanner.document.persistence.ExtractedFact;
import com.financialplanner.document.persistence.ExtractedFactRepository;
import com.financialplanner.document.persistence.FactReviewAction;
import com.financialplanner.document.persistence.FactReviewHistory;
import com.financialplanner.document.persistence.FactReviewHistoryRepository;
import com.financialplanner.document.persistence.FactSourceEvidenceRepository;
import com.financialplanner.organisation.OrganisationAuthorizationService;
import com.financialplanner.organisation.OrganisationContext;
import com.financialplanner.organisation.OrganisationPermission;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FactReviewService {

    private final OrganisationAuthorizationService authorizationService;
    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final ExtractedFactRepository factRepository;
    private final DocumentSourceFragmentRepository fragmentRepository;
    private final FactReviewHistoryRepository historyRepository;
    private final FactSourceEvidenceRepository factSourceEvidenceRepository;
    private final ObjectMapper objectMapper;

    public FactReviewService(
            OrganisationAuthorizationService authorizationService,
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            ExtractedFactRepository factRepository,
            DocumentSourceFragmentRepository fragmentRepository,
            FactReviewHistoryRepository historyRepository,
            FactSourceEvidenceRepository factSourceEvidenceRepository,
            ObjectMapper objectMapper) {
        this.authorizationService = authorizationService;
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.factRepository = factRepository;
        this.fragmentRepository = fragmentRepository;
        this.historyRepository = historyRepository;
        this.factSourceEvidenceRepository = factSourceEvidenceRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<DocumentFactResponse> listFacts(
            UUID organisationId, UUID userId, UUID documentId, UUID versionId) {
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.VIEW);
        requireVersion(organisationId, documentId, versionId);
        return factRepository
                .findAllByOrganisationIdAndDocumentIdAndDocumentVersionIdOrderByCreatedAtAsc(
                        organisationId, documentId, versionId)
                .stream()
                .map(this::response)
                .toList();
    }

    @Transactional
    public DocumentFactResponse review(
            UUID organisationId,
            UUID userId,
            UUID documentId,
            UUID versionId,
            UUID factId,
            FactReviewRequest request) {
        OrganisationContext reviewer = authorizationService.requirePermission(
                userId, organisationId, OrganisationPermission.ANALYSE);
        requireVersion(organisationId, documentId, versionId);
        ExtractedFact fact = factRepository
                .lockByScope(organisationId, documentId, versionId, factId)
                .orElseThrow(DocumentNotFoundException::new);
        String oldValue = fact.getCurrentValue() == null
                ? fact.getOriginalValue()
                : fact.getCurrentValue();
        String newValue = correctedValue(fact, request);
        Instant now = Instant.now();
        try {
            fact.review(request.action(), newValue, reviewer.userId(), now);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            throw new DocumentConflictException(exception.getMessage());
        }
        factRepository.save(fact);
        historyRepository.save(new FactReviewHistory(
                UUID.randomUUID(),
                organisationId,
                versionId,
                factId,
                reviewer.userId(),
                reviewer.role().name(),
                request.action(),
                oldValue,
                fact.getCurrentValue(),
                request.reason(),
                now));
        return response(fact);
    }

    @Transactional(readOnly = true)
    public List<FactReviewHistoryResponse> history(
            UUID organisationId,
            UUID userId,
            UUID documentId,
            UUID versionId,
            UUID factId) {
        authorizationService.requirePermission(userId, organisationId, OrganisationPermission.VIEW);
        requireVersion(organisationId, documentId, versionId);
        factRepository
                .findByOrganisationIdAndDocumentIdAndDocumentVersionIdAndId(
                        organisationId, documentId, versionId, factId)
                .orElseThrow(DocumentNotFoundException::new);
        return historyRepository
                .findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
                        organisationId, versionId, factId)
                .stream()
                .map(entry -> new FactReviewHistoryResponse(
                        entry.getId(),
                        entry.getReviewerUserId(),
                        entry.getReviewerRole(),
                        entry.getAction(),
                        parseJson(entry.getPreviousValue()),
                        parseJson(entry.getNewValue()),
                        entry.getReason(),
                        entry.getCreatedAt()))
                .toList();
    }

    private DocumentFactResponse response(ExtractedFact fact) {
        DocumentSourceFragment fragment = fragmentRepository
                .findByOrganisationIdAndDocumentVersionIdAndId(
                        fact.getOrganisationId(), fact.getDocumentVersionId(), fact.getSourceFragmentId())
                .orElseThrow(DocumentNotFoundException::new);
        return new DocumentFactResponse(
                fact.getId(),
                fact.getFactName(),
                fact.getValueType(),
                parseJson(fact.getOriginalValue()),
                parseJson(fact.getCurrentValue()),
                fact.getCurrency(),
                fact.getUnit(),
                fact.getScale(),
                fact.getPeriodStart(),
                fact.getPeriodEnd(),
                fact.getPeriodLabel(),
                fact.getEntityScope(),
                fact.getCategory(),
                fact.getFactType(),
                "VALIDATED",
                fact.getEvidenceQuote(),
                fact.getConfidence(),
                fact.getExtractionMethod(),
                fact.getPipelineVersion(),
                fact.getReviewStatus(),
                fact.getReviewedByUserId(),
                fact.getReviewedAt(),
                fact.getCreatedAt(),
                sourceAnchor(fragment),
                factSourceEvidenceRepository
                        .findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
                                fact.getOrganisationId(), fact.getDocumentVersionId(), fact.getId())
                        .stream()
                        .map(evidence -> {
                            DocumentSourceFragment evidenceFragment = fragmentRepository
                                    .findByOrganisationIdAndDocumentVersionIdAndId(
                                            fact.getOrganisationId(),
                                            fact.getDocumentVersionId(),
                                            evidence.getSourceFragmentId())
                                    .orElseThrow(DocumentNotFoundException::new);
                            return new DocumentFactResponse.AdditionalSourceEvidenceResponse(
                                    sourceAnchor(evidenceFragment), evidence.getEvidenceQuote());
                        })
                        .toList());
    }

    private static DocumentFactResponse.SourceAnchorResponse sourceAnchor(DocumentSourceFragment fragment) {
        return new DocumentFactResponse.SourceAnchorResponse(
                fragment.getId(),
                fragment.getFormatType(),
                fragment.getAnchorType(),
                fragment.getPageNumber(),
                fragment.getSheetName(),
                fragment.getCellReference(),
                fragment.getRowNumber(),
                fragment.getColumnNumber(),
                fragment.getParagraphReference(),
                fragment.getContentType(),
                fragment.getContentText());
    }

    private String correctedValue(ExtractedFact fact, FactReviewRequest request) {
        if (request.action() == FactReviewAction.CORRECT) {
            JsonNode value = request.correctedValue();
            if (value == null || !matchesValueType(fact.getValueType(), value)) {
                throw new DocumentValidationException(
                        "A correction must provide a value matching the extracted fact type.");
            }
            return serialize(value);
        }
        if (request.correctedValue() != null) {
            throw new DocumentValidationException(
                    "A corrected value is allowed only for a CORRECT review action.");
        }
        return null;
    }

    private static boolean matchesValueType(String type, JsonNode value) {
        return switch (type) {
            case "NUMBER" -> value.isNumber();
            case "STRING" -> value.isTextual() && !value.asText().isBlank();
            case "BOOLEAN" -> value.isBoolean();
            default -> false;
        };
    }

    private void requireVersion(UUID organisationId, UUID documentId, UUID versionId) {
        Document document = documentRepository.findByIdAndOrganisationId(documentId, organisationId)
                .orElseThrow(DocumentNotFoundException::new);
        if (document.getLifecycleStatus() != DocumentLifecycleStatus.ACTIVE) {
            throw new DocumentConflictException("The document is pending deletion and cannot be reviewed.");
        }
        versionRepository
                .findByOrganisationIdAndDocumentIdAndId(organisationId, documentId, versionId)
                .orElseThrow(DocumentNotFoundException::new);
    }

    private String serialize(JsonNode value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new DocumentValidationException("The corrected fact value could not be stored.");
        }
    }

    private JsonNode parseJson(String value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.readTree(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("A stored fact value is not valid JSON.", exception);
        }
    }
}
