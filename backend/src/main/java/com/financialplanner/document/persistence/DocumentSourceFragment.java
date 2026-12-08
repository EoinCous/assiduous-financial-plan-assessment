package com.financialplanner.document.persistence;

import com.financialplanner.document.parser.SourceAnchor;
import com.financialplanner.document.parser.SourceFragment;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_source_fragments")
public class DocumentSourceFragment {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "parse_run_id", nullable = false, updatable = false)
    private UUID parseRunId;

    @Column(name = "fragment_key", nullable = false, length = 512, updatable = false)
    private String fragmentKey;

    @Column(name = "ordinal", nullable = false, updatable = false)
    private int ordinal;

    @Column(name = "format_type", nullable = false, length = 16, updatable = false)
    private String formatType;

    @Column(name = "anchor_type", nullable = false, length = 32, updatable = false)
    private String anchorType;

    @Column(name = "content_type", nullable = false, length = 127, updatable = false)
    private String contentType;

    @Column(name = "content_text", nullable = false, updatable = false)
    private String contentText;

    @Column(name = "anchor_metadata_json", nullable = false, updatable = false)
    private String anchorMetadataJson;

    @Column(name = "metadata_json", nullable = false, updatable = false)
    private String metadataJson;

    @Column(name = "content_sha256", nullable = false, length = 64, updatable = false)
    private String contentSha256;

    @Column(name = "page_number", updatable = false)
    private Integer pageNumber;

    @Column(name = "sheet_name", length = 255, updatable = false)
    private String sheetName;

    @Column(name = "cell_reference", length = 64, updatable = false)
    private String cellReference;

    @Column(name = "row_number", updatable = false)
    private Integer rowNumber;

    @Column(name = "column_number", updatable = false)
    private Integer columnNumber;

    @Column(name = "paragraph_reference", length = 512, updatable = false)
    private String paragraphReference;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DocumentSourceFragment() {
    }

    public DocumentSourceFragment(
            UUID organisationId,
            UUID documentId,
            UUID documentVersionId,
            UUID parseRunId,
            SourceFragment fragment,
            String anchorMetadataJson,
            String metadataJson,
            String contentSha256,
            Instant createdAt) {
        SourceAnchor anchor = fragment.anchor();
        this.id = fragment.id();
        this.organisationId = organisationId;
        this.documentId = documentId;
        this.documentVersionId = documentVersionId;
        this.parseRunId = parseRunId;
        this.fragmentKey = fragment.fragmentKey();
        this.ordinal = fragment.ordinal();
        this.formatType = fragment.formatType();
        this.anchorType = anchor.type().name();
        this.contentType = fragment.contentType();
        this.contentText = fragment.contentText();
        this.anchorMetadataJson = anchorMetadataJson;
        this.metadataJson = metadataJson;
        this.contentSha256 = contentSha256;
        this.pageNumber = anchor.pageNumber();
        this.sheetName = anchor.sheetName();
        this.cellReference = anchor.cellReference();
        this.rowNumber = anchor.rowNumber();
        this.columnNumber = anchor.columnNumber();
        this.paragraphReference = anchor.paragraphReference();
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganisationId() {
        return organisationId;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public UUID getDocumentVersionId() {
        return documentVersionId;
    }

    public String getFragmentKey() {
        return fragmentKey;
    }

    public int getOrdinal() {
        return ordinal;
    }

    public String getFormatType() {
        return formatType;
    }

    public String getAnchorType() {
        return anchorType;
    }

    public String getContentType() {
        return contentType;
    }

    public String getContentText() {
        return contentText;
    }

    public String getAnchorMetadataJson() {
        return anchorMetadataJson;
    }

    public String getMetadataJson() {
        return metadataJson;
    }

    public Integer getPageNumber() {
        return pageNumber;
    }

    public String getSheetName() {
        return sheetName;
    }

    public String getCellReference() {
        return cellReference;
    }

    public Integer getRowNumber() {
        return rowNumber;
    }

    public Integer getColumnNumber() {
        return columnNumber;
    }

    public String getParagraphReference() {
        return paragraphReference;
    }
}
