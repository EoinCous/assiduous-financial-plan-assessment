package com.financialplanner.document.parser;

public record SourceAnchor(
        SourceAnchorType type,
        Integer pageNumber,
        String sheetName,
        String cellReference,
        Integer rowNumber,
        Integer columnNumber,
        String paragraphReference) {

    public static SourceAnchor pdfPage(int pageNumber) {
        return new SourceAnchor(SourceAnchorType.PDF_PAGE, pageNumber, null, null, null, null, null);
    }

    public static SourceAnchor xlsxCell(String sheetName, String cellReference) {
        return new SourceAnchor(
                SourceAnchorType.XLSX_CELL, null, sheetName, cellReference, null, null, null);
    }

    public static SourceAnchor csvCell(int rowNumber, int columnNumber) {
        return new SourceAnchor(
                SourceAnchorType.CSV_ROW, null, null, null, rowNumber, columnNumber, null);
    }

    public static SourceAnchor docxParagraph(String paragraphReference) {
        return new SourceAnchor(
                SourceAnchorType.DOCX_PARAGRAPH, null, null, null, null, null, paragraphReference);
    }
}
