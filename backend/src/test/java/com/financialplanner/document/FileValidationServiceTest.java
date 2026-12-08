package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FileValidationServiceTest {

    private FileValidationService validator;

    @BeforeEach
    void setUp() {
        validator = new FileValidationService(new DocumentUploadProperties(1024, 4096, 20, 300));
    }

    @Test
    void acceptsAParseablePdfAndCsv() throws Exception {
        byte[] pdf;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            pdf = output.toByteArray();
        }

        assertThat(validator.validate("report.pdf", "application/pdf", pdf).detectedMimeType())
                .isEqualTo("application/pdf");
        assertThat(validator.validate("data.csv", "text/csv", "a,b\n1,2".getBytes(StandardCharsets.UTF_8))
                .detectedMimeType()).isEqualTo("text/csv");
    }

    @Test
    void rejectsEmptyOversizedMalformedAndUnsupportedFiles() {
        assertThatThrownBy(() -> validator.validate("empty.csv", "text/csv", new byte[0]))
                .isInstanceOf(DocumentValidationException.class);
        assertThatThrownBy(() -> validator.validate("large.csv", "text/csv", new byte[1025]))
                .isInstanceOf(DocumentValidationException.class);
        assertThatThrownBy(() -> validator.validate("broken.pdf", "application/pdf", "%PDF-bad".getBytes()))
                .isInstanceOf(DocumentValidationException.class);
        assertThatThrownBy(() -> validator.validate("macro.xlsm", "application/vnd.ms-excel", new byte[] {1}))
                .isInstanceOf(DocumentValidationException.class);
    }

    @Test
    void rejectsExtensionMimeAndDetectedSignatureMismatches() {
        assertThatThrownBy(() -> validator.validateMetadata("report.pdf", "text/csv"))
                .isInstanceOf(DocumentValidationException.class);
        assertThatThrownBy(() -> validator.validate(
                        "report.pdf", "application/pdf", "not a pdf".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(DocumentValidationException.class);
    }

    @Test
    void validatesOfficeZipContentsAndRejectsMalformedArchives() throws Exception {
        byte[] officeFile = officeArchive();
        assertThat(validator.validate(
                        "workbook.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        officeFile).detectedMimeType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThatThrownBy(() -> validator.validate(
                        "broken.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        new byte[] {'P', 'K', 3, 4, 1}))
                .isInstanceOf(DocumentValidationException.class);
    }

    private static byte[] officeArchive() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            put(zip, "[Content_Types].xml", "<Types/>");
            put(zip, "xl/workbook.xml", "<workbook/>");
        }
        return output.toByteArray();
    }

    private static void put(ZipOutputStream zip, String name, String content) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
