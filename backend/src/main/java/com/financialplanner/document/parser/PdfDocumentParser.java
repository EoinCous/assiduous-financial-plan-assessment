package com.financialplanner.document.parser;

import com.financialplanner.document.DocumentProcessingProperties;
import com.financialplanner.document.DocumentVersion;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

@Component
public class PdfDocumentParser implements DocumentParser {

    private static final String MIME_TYPE = "application/pdf";
    private final DocumentProcessingProperties properties;

    public PdfDocumentParser(DocumentProcessingProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean supports(String detectedMimeType) {
        return MIME_TYPE.equalsIgnoreCase(detectedMimeType);
    }

    @Override
    public ParsedDocument parse(DocumentVersion version, byte[] content) {
        try (PDDocument document = Loader.loadPDF(content)) {
            if (document.isEncrypted()) {
                throw new DocumentParsingException(
                        "ENCRYPTED_DOCUMENT", "Encrypted PDFs cannot be processed.", false);
            }
            if (document.getNumberOfPages() > properties.getMaxPages()) {
                throw new DocumentParsingException(
                        "PDF_PAGE_LIMIT_EXCEEDED",
                        "The PDF has more pages than the configured processing limit.",
                        false);
            }

            PDFTextStripper stripper = new PDFTextStripper();
            List<SourceFragment> fragments = ParserSupport.newFragmentList();
            List<Integer> ocrPages = new ArrayList<>();
            List<Integer> emptyTextPages = new ArrayList<>();
            for (int pageIndex = 0; pageIndex < document.getNumberOfPages(); pageIndex++) {
                int pageNumber = pageIndex + 1;
                stripper.setStartPage(pageNumber);
                stripper.setEndPage(pageNumber);
                String pageText = stripper.getText(document);
                SourceFragment fragment = ParserSupport.fragment(
                        version,
                        "PDF",
                        "page/" + pageNumber,
                        pageNumber,
                        pageText,
                        SourceAnchor.pdfPage(pageNumber),
                        Map.of("pageNumber", Integer.toString(pageNumber)),
                        properties);
                if (fragment != null) {
                    fragments.add(fragment);
                } else if (containsImage(document.getPage(pageIndex))) {
                    ocrPages.add(pageNumber);
                } else {
                    emptyTextPages.add(pageNumber);
                }
            }
            if (fragments.isEmpty() && ocrPages.isEmpty()) {
                throw new DocumentParsingException(
                        "NO_EXTRACTABLE_TEXT",
                        "The PDF does not contain extractable text or OCR-readable page images.",
                        false);
            }
            return ParserSupport.parsed(
                    "PDF",
                    "pdfbox",
                    "3",
                    fragments,
                    !ocrPages.isEmpty(),
                    ocrPages,
                    Map.of(
                            "pageCount", Integer.toString(document.getNumberOfPages()),
                            "emptyTextPages", emptyTextPages.toString()),
                    properties);
        } catch (DocumentParsingException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new DocumentParsingException(
                    "MALFORMED_PDF", "The PDF file is malformed or cannot be read.", false, exception);
        }
    }

    private boolean containsImage(PDPage page) throws IOException {
        return resourcesContainImage(page.getResources(), 0);
    }

    private boolean resourcesContainImage(PDResources resources, int depth) throws IOException {
        if (resources == null || depth > 8) {
            return false;
        }
        for (var name : resources.getXObjectNames()) {
            PDXObject object = resources.getXObject(name);
            if (object instanceof org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject) {
                return true;
            }
            if (object instanceof PDFormXObject form
                    && resourcesContainImage(form.getResources(), depth + 1)) {
                return true;
            }
        }
        return false;
    }
}
