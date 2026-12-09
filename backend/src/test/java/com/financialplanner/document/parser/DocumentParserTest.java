package com.financialplanner.document.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.financialplanner.document.DocumentProcessingProperties;
import com.financialplanner.document.DocumentUploadProperties;
import com.financialplanner.document.DocumentVersion;
import com.financialplanner.document.FileValidationService;
import com.financialplanner.document.ocr.UnavailableOcrAdapter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DocumentParserTest {

    private DocumentProcessingProperties properties;
    private DocumentVersion version;

    @BeforeEach
    void setUp() {
        properties = new DocumentProcessingProperties();
        UUID organisationId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        version = DocumentVersion.create(
                versionId,
                organisationId,
                documentId,
                1,
                "fixture.csv",
                "text/csv",
                1,
                "company-documents",
                "organisations/" + organisationId + "/documents/" + documentId
                        + "/versions/" + versionId + "/fixture",
                UUID.randomUUID(),
                "fixture-key-1");
    }

    @Test
    void parsesPdfPagesAndCreatesVerifiedPageAnchors() throws IOException {
        ParsedDocument parsed = new PdfDocumentParser(properties).parse(version, pdfWithText("Revenue 123"));

        assertThat(parsed.fragments()).singleElement().satisfies(fragment -> {
            assertThat(fragment.contentText()).contains("Revenue 123");
            assertThat(fragment.anchor().type()).isEqualTo(SourceAnchorType.PDF_PAGE);
            assertThat(fragment.anchor().pageNumber()).isEqualTo(1);
        });
        new SourceAnchorValidator().validate(parsed);
    }

    @Test
    void parsesTextFromEveryPageAndReportsPagesWithNoText() throws IOException {
        ParsedDocument parsed = new PdfDocumentParser(properties).parse(
                version, pdfWithPages("Revenue 123", "", "Operating profit 45"));

        assertThat(parsed.metadata().get("pageCount")).isEqualTo("3");
        assertThat(parsed.fragments())
                .extracting(fragment -> fragment.anchor().pageNumber())
                .containsExactly(1, 3);
    }

    @Test
    void imageOnlyPdfRequiresOcrRatherThanReportingSuccessfulTextExtraction() throws IOException {
        ParsedDocument parsed = new PdfDocumentParser(properties).parse(version, imageOnlyPdf());

        assertThat(parsed.requiresOcr()).isTrue();
        assertThat(parsed.ocrPages()).containsExactly(1);
        assertThat(parsed.fragments()).isEmpty();
    }

    @Test
    void parsesWorkbookCellsWithActualSheetAndCellReferences() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("FY 2025");
            sheet.createRow(0).createCell(0).setCellValue("Revenue");
            sheet.getRow(0).createCell(1).setCellValue(123.0);
            workbook.write(output);
        }

        ParsedDocument parsed = new XlsxDocumentParser(properties).parse(version, output.toByteArray());

        assertThat(parsed.fragments())
                .extracting(fragment -> fragment.anchor().sheetName() + "!" + fragment.anchor().cellReference())
                .containsExactly("FY 2025!A1", "FY 2025!B1");
        new SourceAnchorValidator().validate(parsed);
    }

    @Test
    void parsesCsvWithOneBasedRowAndColumnReferences() {
        ParsedDocument parsed = new CsvDocumentParser(properties)
                .parse(version, "Revenue,123\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        assertThat(parsed.fragments()).hasSize(2);
        assertThat(parsed.fragments().get(1).anchor().rowNumber()).isEqualTo(1);
        assertThat(parsed.fragments().get(1).anchor().columnNumber()).isEqualTo(2);
        new SourceAnchorValidator().validate(parsed);
    }

    @Test
    void parsesDocxParagraphsWithStableParagraphReferences() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (XWPFDocument document = new XWPFDocument()) {
            document.createParagraph().createRun().setText("Revenue 123");
            document.write(output);
        }

        ParsedDocument parsed = new DocxDocumentParser(properties).parse(version, output.toByteArray());

        assertThat(parsed.fragments()).singleElement().satisfies(fragment -> {
            assertThat(fragment.anchor().type()).isEqualTo(SourceAnchorType.DOCX_PARAGRAPH);
            assertThat(fragment.anchor().paragraphReference()).isEqualTo("body/paragraph/000001");
            assertThat(fragment.contentText()).isEqualTo("Revenue 123");
        });
        new SourceAnchorValidator().validate(parsed);
    }

    @Test
    void rejectsMalformedAndUnsupportedDocuments() {
        assertThatThrownBy(() -> new PdfDocumentParser(properties).parse(version, new byte[] {1, 2, 3}))
                .isInstanceOf(DocumentParsingException.class)
                .hasMessageContaining("malformed");
        assertThatThrownBy(() -> new DocumentParserRegistry(java.util.List.of(
                        new PdfDocumentParser(properties),
                        new XlsxDocumentParser(properties),
                        new CsvDocumentParser(properties),
                        new DocxDocumentParser(properties)))
                .parserFor("application/msword"))
                .isInstanceOf(DocumentParsingException.class)
                .hasMessageContaining("not supported");
    }

    @Test
    void rejectsEncryptedAndImageFreeBlankPdfs() throws IOException {
        ByteArrayOutputStream encryptedOutput = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            StandardProtectionPolicy policy = new StandardProtectionPolicy(
                    "owner-password", "user-password", new AccessPermission());
            policy.setEncryptionKeyLength(128);
            document.protect(policy);
            document.save(encryptedOutput);
        }
        FileValidationService fileValidation = new FileValidationService(
                new DocumentUploadProperties(1024 * 1024, 4 * 1024 * 1024, 100, 300));
        assertThatThrownBy(() -> fileValidation.validate(
                        "encrypted.pdf", "application/pdf", encryptedOutput.toByteArray()))
                .isInstanceOf(com.financialplanner.document.DocumentValidationException.class)
                .hasMessageContaining("Encrypted");

        assertThatThrownBy(() -> new PdfDocumentParser(properties).parse(version, blankPdf()))
                .isInstanceOf(DocumentParsingException.class)
                .hasMessageContaining("does not contain extractable text");
    }

    @Test
    void ocrAdapterReportsUnavailableExplicitly() {
        var result = new UnavailableOcrAdapter().extract(version, new byte[] {1}, java.util.List.of(1), 100);

        assertThat(result.status()).isEqualTo(com.financialplanner.document.ocr.OcrResult.Status.UNAVAILABLE);
        assertThat(result.safeErrorCode()).isEqualTo("OCR_ADAPTER_UNAVAILABLE");
    }

    private static byte[] pdfWithText(String text) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(25, 700);
                stream.showText(text);
                stream.endText();
            }
            document.save(output);
        }
        return output.toByteArray();
    }

    private static byte[] pdfWithPages(String... texts) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            for (String text : texts) {
                PDPage page = new PDPage(PDRectangle.LETTER);
                document.addPage(page);
                if (!text.isEmpty()) {
                    try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                        stream.beginText();
                        stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        stream.newLineAtOffset(25, 700);
                        stream.showText(text);
                        stream.endText();
                    }
                }
            }
            document.save(output);
        }
        return output.toByteArray();
    }

    private static byte[] imageOnlyPdf() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            var imageData = new java.awt.image.BufferedImage(
                    2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB);
            var image = LosslessFactory.createFromImage(document, imageData);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.drawImage(image, 25, 25);
            }
            document.save(output);
        }
        return output.toByteArray();
    }

    private static byte[] blankPdf() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(PDRectangle.LETTER));
            document.save(output);
        }
        return output.toByteArray();
    }
}
