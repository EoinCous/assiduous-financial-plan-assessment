package com.financialplanner.document.parser;

import com.financialplanner.document.DocumentProcessingProperties;
import com.financialplanner.document.DocumentVersion;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.springframework.stereotype.Component;

@Component
public class DocxDocumentParser implements DocumentParser {

    private static final String MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private final DocumentProcessingProperties properties;

    public DocxDocumentParser(DocumentProcessingProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean supports(String detectedMimeType) {
        return MIME_TYPE.equalsIgnoreCase(detectedMimeType);
    }

    @Override
    public ParsedDocument parse(DocumentVersion version, byte[] content) {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(content))) {
            var fragments = ParserSupport.newFragmentList();
            int[] ordinal = {0};
            for (int bodyIndex = 0; bodyIndex < document.getBodyElements().size(); bodyIndex++) {
                IBodyElement element = document.getBodyElements().get(bodyIndex);
                if (element instanceof XWPFParagraph paragraph) {
                    addParagraph(
                            version,
                            paragraph,
                            "body/paragraph/" + String.format("%06d", bodyIndex + 1),
                            fragments,
                            ordinal);
                } else if (element instanceof XWPFTable table) {
                    addTable(version, table, "body/table/" + String.format("%06d", bodyIndex + 1),
                            fragments, ordinal);
                }
            }
            if (fragments.isEmpty()) {
                throw new DocumentParsingException(
                        "NO_EXTRACTABLE_PARAGRAPHS",
                        "The DOCX document contains no non-empty paragraphs.",
                        false);
            }
            return ParserSupport.parsed(
                    "DOCX",
                    "apache-poi",
                    "5",
                    fragments,
                    false,
                    java.util.List.of(),
                    Map.of("paragraphCount", Integer.toString(fragments.size())),
                    properties);
        } catch (DocumentParsingException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new DocumentParsingException(
                    "MALFORMED_DOCX", "The DOCX document is malformed or cannot be read.", false, exception);
        }
    }

    private void addTable(
            DocumentVersion version,
            XWPFTable table,
            String tableReference,
            java.util.List<SourceFragment> fragments,
            int[] ordinal) {
        for (int row = 0; row < table.getRows().size(); row++) {
            var cells = table.getRow(row).getTableCells();
            for (int column = 0; column < cells.size(); column++) {
                var cell = cells.get(column);
                for (int paragraph = 0; paragraph < cell.getParagraphs().size(); paragraph++) {
                    String reference = tableReference
                            + "/row/" + (row + 1)
                            + "/cell/" + (column + 1)
                            + "/paragraph/" + (paragraph + 1);
                    addParagraph(
                            version,
                            cell.getParagraphs().get(paragraph),
                            reference,
                            fragments,
                            ordinal);
                }
            }
        }
    }

    private void addParagraph(
            DocumentVersion version,
            XWPFParagraph paragraph,
            String reference,
            java.util.List<SourceFragment> fragments,
            int[] ordinal) {
        SourceFragment fragment = ParserSupport.fragment(
                version,
                "DOCX",
                reference,
                ++ordinal[0],
                paragraph.getText(),
                SourceAnchor.docxParagraph(reference),
                Map.of("paragraphReference", reference),
                properties);
        if (ordinal[0] > properties.getMaxFragments()) {
            throw new DocumentParsingException(
                    "TOO_MANY_SOURCE_FRAGMENTS",
                    "The document contains more source fragments than the configured limit.",
                    false);
        }
        if (fragment != null) {
            fragments.add(fragment);
        }
    }
}
