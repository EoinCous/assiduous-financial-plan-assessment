package com.financialplanner.document.parser;

import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class SourceAnchorValidator {

    public void validate(ParsedDocument parsed) {
        Set<String> keys = new HashSet<>();
        Set<java.util.UUID> ids = new HashSet<>();
        for (SourceFragment fragment : parsed.fragments()) {
            if (fragment == null
                    || fragment.contentText() == null
                    || fragment.contentText().isBlank()
                    || !keys.add(fragment.fragmentKey())
                    || !ids.add(fragment.id())
                    || fragment.ordinal() <= 0) {
                throw invalidAnchor();
            }
            SourceAnchor anchor = fragment.anchor();
            if (anchor == null || !validForFormat(parsed, fragment, anchor)) {
                throw invalidAnchor();
            }
        }
    }

    private boolean validForFormat(ParsedDocument parsed, SourceFragment fragment, SourceAnchor anchor) {
        return switch (anchor.type()) {
            case PDF_PAGE -> "PDF".equals(parsed.formatType())
                    && anchor.pageNumber() != null
                    && anchor.pageNumber() > 0
                    && anchor.pageNumber() <= parsePositiveInt(parsed.metadata().get("pageCount"))
                    && fragment.formatType().equals("PDF");
            case XLSX_CELL, XLSX_RANGE -> "XLSX".equals(parsed.formatType())
                    && anchor.sheetName() != null
                    && !anchor.sheetName().isBlank()
                    && anchor.cellReference() != null
                    && anchor.cellReference().matches("\\$?[A-Z]{1,3}\\$?[1-9][0-9]*")
                    && anchor.sheetName().equals(fragment.metadata().get("sheetName"))
                    && anchor.cellReference().equals(fragment.metadata().get("cellReference"))
                    && fragment.formatType().equals("XLSX");
            case CSV_ROW -> "CSV".equals(parsed.formatType())
                    && anchor.rowNumber() != null
                    && anchor.rowNumber() > 0
                    && anchor.columnNumber() != null
                    && anchor.columnNumber() > 0
                    && fragment.formatType().equals("CSV");
            case DOCX_PARAGRAPH -> "DOCX".equals(parsed.formatType())
                    && anchor.paragraphReference() != null
                    && !anchor.paragraphReference().isBlank()
                    && anchor.paragraphReference().equals(fragment.metadata().get("paragraphReference"))
                    && fragment.formatType().equals("DOCX");
        };
    }

    private static int parsePositiveInt(String value) {
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : 0;
        } catch (RuntimeException exception) {
            return 0;
        }
    }

    private static DocumentParsingException invalidAnchor() {
        return new DocumentParsingException(
                "INVALID_SOURCE_ANCHOR",
                "The parser produced a source anchor that cannot be verified.",
                false);
    }
}
