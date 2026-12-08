package com.financialplanner.document.parser;

import com.financialplanner.document.DocumentProcessingProperties;
import com.financialplanner.document.DocumentVersion;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellReference;
import org.springframework.stereotype.Component;

@Component
public class XlsxDocumentParser implements DocumentParser {

    private static final String MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private final DocumentProcessingProperties properties;

    public XlsxDocumentParser(DocumentProcessingProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean supports(String detectedMimeType) {
        return MIME_TYPE.equalsIgnoreCase(detectedMimeType);
    }

    @Override
    public ParsedDocument parse(DocumentVersion version, byte[] content) {
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(content))) {
            DataFormatter formatter = new DataFormatter();
            var fragments = ParserSupport.newFragmentList();
            int ordinal = 0;
            for (int sheetIndex = 0; sheetIndex < workbook.getNumberOfSheets(); sheetIndex++) {
                var sheet = workbook.getSheetAt(sheetIndex);
                String sheetName = sheet.getSheetName();
                for (Row row : sheet) {
                    for (Cell cell : row) {
                        String value = formatter.formatCellValue(cell).strip();
                        if (value.isEmpty()) {
                            continue;
                        }
                        ordinal++;
                        if (ordinal > properties.getMaxFragments()) {
                            throw new DocumentParsingException(
                                    "TOO_MANY_SOURCE_FRAGMENTS",
                                    "The workbook contains more source fragments than the configured limit.",
                                    false);
                        }
                        String reference = new CellReference(cell.getRowIndex(), cell.getColumnIndex())
                                .formatAsString();
                        String key = "sheet/" + sheetIndex + "/cell/" + reference;
                        Map<String, String> metadata = cell.getCellType()
                                        == org.apache.poi.ss.usermodel.CellType.FORMULA
                                ? Map.of(
                                        "sheetName", sheetName,
                                        "cellReference", reference,
                                        "formula", cell.getCellFormula(),
                                        "cachedDisplayValue", value)
                                : Map.of(
                                        "sheetName", sheetName,
                                        "cellReference", reference,
                                        "formula", "false");
                        fragments.add(ParserSupport.fragment(
                                version,
                                "XLSX",
                                key,
                                ordinal,
                                value,
                                SourceAnchor.xlsxCell(sheetName, reference),
                                metadata,
                                properties));
                    }
                }
            }
            if (fragments.isEmpty()) {
                throw new DocumentParsingException(
                        "NO_EXTRACTABLE_CELLS",
                        "The workbook does not contain non-empty cells.",
                        false);
            }
            return ParserSupport.parsed(
                    "XLSX",
                    "apache-poi",
                    "5",
                    fragments,
                    false,
                    java.util.List.of(),
                    Map.of("sheetCount", Integer.toString(workbook.getNumberOfSheets())),
                    properties);
        } catch (DocumentParsingException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new DocumentParsingException(
                    "MALFORMED_XLSX", "The XLSX workbook is malformed or cannot be read.", false, exception);
        }
    }
}
