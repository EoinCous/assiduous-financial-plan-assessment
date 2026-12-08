package com.financialplanner.document;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;

@Service
public class FileValidationService {

    private static final String PDF_MIME = "application/pdf";
    private static final String XLSX_MIME =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String CSV_MIME = "text/csv";
    private static final String DOCX_MIME =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private final DocumentUploadProperties properties;

    public FileValidationService(DocumentUploadProperties properties) {
        this.properties = properties;
    }

    public ValidationResult validate(String filename, String declaredMimeType, byte[] bytes) {
        String normalizedDeclaredType = validateMetadata(filename, declaredMimeType);
        if (bytes == null || bytes.length == 0) {
            throw new DocumentValidationException("Empty files cannot be uploaded.");
        }
        if (bytes.length > properties.maxFileSizeBytes()) {
            throw new DocumentValidationException("The uploaded file exceeds the configured size limit.");
        }
        String extension = extension(filename);
        String detectedMimeType = switch (extension) {
            case "pdf" -> validatePdf(bytes);
            case "xlsx" -> validateOfficeArchive(bytes, true);
            case "docx" -> validateOfficeArchive(bytes, false);
            case "csv" -> validateCsv(bytes);
            default -> throw new DocumentValidationException("This file format is not supported.");
        };
        if (!detectedMimeType.equals(normalizedDeclaredType)) {
            throw new DocumentValidationException(
                    "The filename extension, declared content type, and detected file format must agree.");
        }
        return new ValidationResult(detectedMimeType, bytes.length);
    }

    public String validateMetadata(String filename, String declaredMimeType) {
        if (filename == null || filename.isBlank() || filename.length() > 255
                || containsControlCharacter(filename)) {
            throw new DocumentValidationException("The filename is invalid.");
        }
        if (declaredMimeType == null || declaredMimeType.isBlank()) {
            throw new DocumentValidationException("A supported declared content type is required.");
        }
        String extension = extension(filename);
        String normalizedDeclaredType = declaredMimeType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        String expectedType = switch (extension) {
            case "pdf" -> PDF_MIME;
            case "xlsx" -> XLSX_MIME;
            case "csv" -> CSV_MIME;
            case "docx" -> DOCX_MIME;
            default -> throw new DocumentValidationException("This file format is not supported.");
        };
        if (!expectedType.equals(normalizedDeclaredType)) {
            throw new DocumentValidationException(
                    "The filename extension and declared content type must agree.");
        }
        return normalizedDeclaredType;
    }

    private String validatePdf(byte[] bytes) {
        if (bytes.length < 10 || !startsWith(bytes, "%PDF-".getBytes(StandardCharsets.US_ASCII))) {
            throw new DocumentValidationException("The PDF file signature is invalid.");
        }
        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted() || document.getNumberOfPages() == 0) {
                throw new DocumentValidationException("Encrypted or empty-page PDF files are not supported.");
            }
        } catch (DocumentValidationException exception) {
            throw exception;
        } catch (InvalidPasswordException exception) {
            throw new DocumentValidationException("Encrypted PDF files are not supported.");
        } catch (IOException | RuntimeException exception) {
            throw new DocumentValidationException("The PDF file is malformed or cannot be parsed.");
        }
        return PDF_MIME;
    }

    private String validateOfficeArchive(byte[] bytes, boolean spreadsheet) {
        if (bytes.length < 4 || bytes[0] != 'P' || bytes[1] != 'K') {
            throw new DocumentValidationException("The Office file signature is invalid.");
        }
        Set<String> entries = new HashSet<>();
        ByteArrayOutputStream contentTypesXml = new ByteArrayOutputStream();
        ByteArrayOutputStream mainDocumentXml = new ByteArrayOutputStream();
        long expandedSize = 0;
        int entryCount = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > properties.maxArchiveEntries()) {
                    throw new DocumentValidationException("The Office archive contains too many entries.");
                }
                String name = entry.getName();
                if (name.startsWith("/") || name.contains("\\") || name.contains("../")
                        || name.equals("..")) {
                    throw new DocumentValidationException("The Office archive contains an unsafe entry path.");
                }
                entries.add(name);
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    expandedSize += read;
                    if (expandedSize > properties.maxUncompressedSizeBytes()) {
                        throw new DocumentValidationException("The Office archive expands beyond the allowed limit.");
                    }
                    if (expandedSize > (long) bytes.length * 100L) {
                        throw new DocumentValidationException("The Office archive compression ratio is suspicious.");
                    }
                    if (name.equals("[Content_Types].xml")
                            || name.equals(spreadsheet ? "xl/workbook.xml" : "word/document.xml")) {
                        ByteArrayOutputStream target = name.equals("[Content_Types].xml")
                                ? contentTypesXml
                                : mainDocumentXml;
                        target.write(buffer, 0, read);
                    }
                }
                zip.closeEntry();
            }
        } catch (DocumentValidationException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new DocumentValidationException("The Office archive is malformed or incomplete.");
        }
        boolean validStructure = entries.contains("[Content_Types].xml")
                && (spreadsheet
                        ? entries.contains("xl/workbook.xml")
                        : entries.contains("word/document.xml"));
        if (!validStructure) {
            throw new DocumentValidationException("The Office archive does not contain a valid document structure.");
        }
        validateXml(contentTypesXml.toByteArray());
        validateXml(mainDocumentXml.toByteArray());
        return spreadsheet ? XLSX_MIME : DOCX_MIME;
    }

    private static void validateXml(byte[] bytes) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            Document parsed = factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
            if (parsed.getDocumentElement() == null) {
                throw new DocumentValidationException("The Office XML structure is incomplete.");
            }
        } catch (DocumentValidationException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new DocumentValidationException("The Office XML structure is malformed.");
        }
    }

    private String validateCsv(byte[] bytes) {
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
        } catch (CharacterCodingException exception) {
            throw new DocumentValidationException("CSV files must be valid UTF-8 text.");
        }
        for (byte value : bytes) {
            if (value == 0 || (value < 0x20 && value != '\n' && value != '\r' && value != '\t')) {
                throw new DocumentValidationException("The CSV file contains unsupported control characters.");
            }
        }
        return CSV_MIME;
    }

    private static String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot <= 0 || dot == filename.length() - 1) {
            throw new DocumentValidationException("A supported filename extension is required.");
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean startsWith(byte[] value, byte[] prefix) {
        if (value.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (value[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsControlCharacter(String value) {
        return value.chars().anyMatch(character -> character < 0x20 || character == 0x7f);
    }

    public record ValidationResult(String detectedMimeType, long sizeBytes) {
    }
}
