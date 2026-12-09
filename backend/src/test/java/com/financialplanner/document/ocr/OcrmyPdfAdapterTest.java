package com.financialplanner.document.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.financialplanner.document.DocumentProcessingProperties;
import com.financialplanner.document.DocumentVersion;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

class OcrmyPdfAdapterTest {

    @Test
    void extractsTextOnlyFromRequestedPagesAndPreservesPageNumbers() throws IOException {
        OcrRuntimeProperties runtimeProperties = new OcrRuntimeProperties();
        DocumentProcessingProperties processingProperties = new DocumentProcessingProperties();
        AtomicReference<List<String>> invokedCommand = new AtomicReference<>();
        OcrCommandRunner commandRunner = (command, directory, timeout) -> {
            invokedCommand.set(command);
            assertThat(timeout).isEqualTo(processingProperties.getMaxOcrProcessingSeconds());
            try {
                Files.write(directory.resolve(command.get(command.size() - 1)), pdfWithText("", "Scanned revenue 42"));
            } catch (IOException exception) {
                throw new IllegalStateException(exception);
            }
        };
        OcrmyPdfAdapter adapter =
                new OcrmyPdfAdapter(runtimeProperties, processingProperties, commandRunner);

        OcrResult result = adapter.extract(
                documentVersion(),
                pdfWithText("", ""),
                List.of(2),
                processingProperties.getMaxOcrOutputCharacters());

        assertThat(result.status()).isEqualTo(OcrResult.Status.AVAILABLE);
        assertThat(result.pages()).singleElement().satisfies(page -> {
            assertThat(page.pageNumber()).isEqualTo(2);
            assertThat(page.text()).contains("Scanned revenue 42");
        });
        assertThat(invokedCommand.get()).containsSubsequence(
                "--skip-text",
                "--pages",
                "2",
                "--language",
                "eng",
                "--jobs",
                "1");
    }

    @Test
    void rejectsPageReferencesOutsideTheSourcePdfBeforeInvokingOcr() throws IOException {
        AtomicReference<Boolean> invoked = new AtomicReference<>(false);
        OcrmyPdfAdapter adapter = new OcrmyPdfAdapter(
                new OcrRuntimeProperties(),
                new DocumentProcessingProperties(),
                (command, directory, timeout) -> invoked.set(true));

        assertThatThrownBy(() -> adapter.extract(
                        documentVersion(),
                        pdfWithText("", ""),
                        List.of(3),
                        100))
                .isInstanceOf(OcrProcessingException.class)
                .hasMessageContaining("invalid PDF page");
        assertThat(invoked.get()).isFalse();
    }

    @Test
    void rejectsOutputWithDifferentPageCount() throws IOException {
        OcrmyPdfAdapter adapter = new OcrmyPdfAdapter(
                new OcrRuntimeProperties(),
                new DocumentProcessingProperties(),
                (command, directory, timeout) -> {
                    try {
                        Files.write(
                                directory.resolve(command.get(command.size() - 1)),
                                pdfWithSinglePageText("Recognized text"));
                    } catch (IOException exception) {
                        throw new IllegalStateException(exception);
                    }
                });

        assertThatThrownBy(() -> adapter.extract(
                        documentVersion(),
                        pdfWithText("", ""),
                        List.of(1),
                        100))
                .isInstanceOf(OcrProcessingException.class)
                .hasMessageContaining("page count");
    }

    @Test
    void preservesSafeRuntimeErrorsFromTheAdapter() {
        DocumentProcessingProperties processingProperties = new DocumentProcessingProperties();
        var executor = Executors.newSingleThreadExecutor();
        try {
            OcrExecutionService service = new OcrExecutionService(
                    (version, content, pages, maximumOutputCharacters) -> {
                        throw new OcrProcessingException(
                                "OCR_RUNTIME_UNAVAILABLE",
                                "The OCR runtime is not installed or configured on the backend.",
                                false);
                    },
                    processingProperties,
                    executor);

            assertThatThrownBy(() -> service.extract(documentVersion(), new byte[] {1}, List.of(1)))
                    .isInstanceOfSatisfying(OcrProcessingException.class, exception ->
                            assertThat(exception.getErrorCode()).isEqualTo("OCR_RUNTIME_UNAVAILABLE"));
        } finally {
            executor.shutdownNow();
        }
    }

    private static DocumentVersion documentVersion() {
        UUID organisationId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        return DocumentVersion.create(
                versionId,
                organisationId,
                documentId,
                1,
                "scanned.pdf",
                "application/pdf",
                10,
                "company-documents",
                "organisations/" + organisationId + "/documents/" + documentId
                        + "/versions/" + versionId + "/object",
                UUID.randomUUID(),
                "ocr-test-" + UUID.randomUUID());
    }

    private static byte[] pdfWithText(String firstPage, String secondPage) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            addPage(document, firstPage);
            addPage(document, secondPage);
            document.save(output);
        }
        return output.toByteArray();
    }

    private static byte[] pdfWithSinglePageText(String text) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            addPage(document, text);
            document.save(output);
        }
        return output.toByteArray();
    }

    private static void addPage(PDDocument document, String text) throws IOException {
        PDPage page = new PDPage();
        document.addPage(page);
        if (text.isBlank()) {
            return;
        }
        try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
            stream.beginText();
            stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
            stream.newLineAtOffset(25, 700);
            stream.showText(text);
            stream.endText();
        }
    }
}
