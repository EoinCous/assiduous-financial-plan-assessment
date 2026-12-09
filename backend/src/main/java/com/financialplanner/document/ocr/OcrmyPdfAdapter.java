package com.financialplanner.document.ocr;

import com.financialplanner.document.DocumentProcessingProperties;
import com.financialplanner.document.DocumentVersion;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "app.document-processing.ocr",
        name = "enabled",
        havingValue = "true")
public class OcrmyPdfAdapter implements OcrAdapter {

    private static final Logger LOGGER = LoggerFactory.getLogger(OcrmyPdfAdapter.class);
    private final OcrRuntimeProperties runtimeProperties;
    private final DocumentProcessingProperties processingProperties;
    private final OcrCommandRunner commandRunner;

    public OcrmyPdfAdapter(
            OcrRuntimeProperties runtimeProperties,
            DocumentProcessingProperties processingProperties,
            OcrCommandRunner commandRunner) {
        this.runtimeProperties = runtimeProperties;
        this.processingProperties = processingProperties;
        this.commandRunner = commandRunner;
    }

    @Override
    public OcrResult extract(
            DocumentVersion version,
            byte[] content,
            List<Integer> pageNumbers,
            int maximumOutputCharacters) {
        if (content == null || content.length == 0 || pageNumbers == null || pageNumbers.isEmpty()) {
            throw new OcrProcessingException(
                    "INVALID_OCR_REQUEST", "OCR requires PDF content and at least one source page.", false);
        }

        Path temporaryDirectory = null;
        try {
            temporaryDirectory = createPrivateTemporaryDirectory();
            Path input = temporaryDirectory.resolve("source.pdf");
            Path output = temporaryDirectory.resolve("ocr-output.pdf");
            Files.write(input, content);
            int sourcePageCount = validateRequestedPages(content, pageNumbers);

            List<String> command = List.of(
                    runtimeProperties.getCommand(),
                    "--skip-text",
                    "--pages",
                    pageExpression(pageNumbers),
                    "--language",
                    runtimeProperties.getLanguages(),
                    "--jobs",
                    "1",
                    "--optimize",
                    "0",
                    "--output-type",
                    "pdf",
                    input.getFileName().toString(),
                    output.getFileName().toString());
            commandRunner.run(
                    command,
                    temporaryDirectory,
                    processingProperties.getMaxOcrProcessingSeconds());
            if (!Files.isRegularFile(output)) {
                throw new OcrProcessingException(
                        "OCR_OUTPUT_MISSING", "The OCR runtime did not produce a searchable PDF.", false);
            }
            if (Files.size(output) > processingProperties.getMaxOcrOutputPdfBytes()) {
                throw new OcrProcessingException(
                        "OCR_OUTPUT_LIMIT_EXCEEDED", "OCR output exceeds the configured file limit.", false);
            }
            return extractPageText(output, pageNumbers, sourcePageCount, maximumOutputCharacters);
        } catch (OcrProcessingException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new OcrProcessingException(
                    "OCR_TEMPORARY_STORAGE_FAILED",
                    "OCR could not access its temporary processing files.",
                    true,
                    exception);
        } finally {
            if (temporaryDirectory != null) {
                deleteTemporaryDirectory(temporaryDirectory);
            }
        }
    }

    private int validateRequestedPages(byte[] content, List<Integer> pageNumbers) {
        try (PDDocument document = Loader.loadPDF(content)) {
            if (document.isEncrypted()) {
                throw new OcrProcessingException(
                        "ENCRYPTED_DOCUMENT", "Encrypted PDFs cannot be processed.", false);
            }
            if (pageNumbers.stream().anyMatch(page ->
                    page == null || page < 1 || page > document.getNumberOfPages())
                    || pageNumbers.stream().distinct().count() != pageNumbers.size()) {
                throw new OcrProcessingException(
                        "INVALID_OCR_SOURCE_REFERENCE", "OCR requested an invalid PDF page.", false);
            }
            return document.getNumberOfPages();
        } catch (IOException exception) {
            throw new OcrProcessingException(
                    "MALFORMED_PDF", "The PDF file is malformed or cannot be read.", false, exception);
        }
    }

    private OcrResult extractPageText(
            Path output,
            List<Integer> pageNumbers,
            int sourcePageCount,
            int maximumOutputCharacters) {
        try (PDDocument document = Loader.loadPDF(output.toFile())) {
            if (document.getNumberOfPages() != sourcePageCount) {
                throw new OcrProcessingException(
                        "INVALID_OCR_OUTPUT",
                        "The OCR output does not match the source PDF page count.",
                        false);
            }
            PDFTextStripper stripper = new PDFTextStripper();
            List<OcrResult.OcrPageText> pages = new ArrayList<>();
            int totalCharacters = 0;
            for (int pageNumber : pageNumbers) {
                if (pageNumber > document.getNumberOfPages()) {
                    throw new OcrProcessingException(
                            "INVALID_OCR_OUTPUT",
                            "The OCR output does not match the source PDF page count.",
                            false);
                }
                stripper.setStartPage(pageNumber);
                stripper.setEndPage(pageNumber);
                String text = stripper.getText(document).strip();
                if (text.isBlank()) {
                    throw new OcrProcessingException(
                            "OCR_EMPTY_PAGE",
                            "OCR did not produce readable text for every requested page.",
                            false);
                }
                totalCharacters += text.length();
                if (totalCharacters > maximumOutputCharacters) {
                    throw new OcrProcessingException(
                            "OCR_OUTPUT_LIMIT_EXCEEDED", "OCR output exceeds the configured character limit.", false);
                }
                pages.add(new OcrResult.OcrPageText(pageNumber, text));
            }
            return new OcrResult(OcrResult.Status.AVAILABLE, pages, null);
        } catch (OcrProcessingException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new OcrProcessingException(
                    "INVALID_OCR_OUTPUT", "The OCR runtime produced an unreadable PDF.", false, exception);
        }
    }

    private Path createPrivateTemporaryDirectory() throws IOException {
        try {
            return Files.createTempDirectory(
                    "document-ocr-",
                    PosixFilePermissions.asFileAttribute(
                            PosixFilePermissions.fromString("rwx------")));
        } catch (UnsupportedOperationException exception) {
            return Files.createTempDirectory("document-ocr-");
        }
    }

    private String pageExpression(List<Integer> pageNumbers) {
        return pageNumbers.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private void deleteTemporaryDirectory(Path directory) {
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException exception) {
            LOGGER.warn("OCR temporary files could not be completely removed errorCode=OCR_CLEANUP_FAILED");
        }
    }
}
