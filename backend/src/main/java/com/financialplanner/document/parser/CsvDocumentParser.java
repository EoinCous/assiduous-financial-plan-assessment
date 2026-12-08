package com.financialplanner.document.parser;

import com.financialplanner.document.DocumentProcessingProperties;
import com.financialplanner.document.DocumentVersion;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.springframework.stereotype.Component;

@Component
public class CsvDocumentParser implements DocumentParser {

    private final DocumentProcessingProperties properties;

    public CsvDocumentParser(DocumentProcessingProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean supports(String detectedMimeType) {
        return "text/csv".equalsIgnoreCase(detectedMimeType);
    }

    @Override
    public ParsedDocument parse(DocumentVersion version, byte[] content) {
        try {
            var decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            String csv = decoder.decode(ByteBuffer.wrap(content)).toString();
            var fragments = ParserSupport.newFragmentList();
            try (CSVParser parser = CSVFormat.DEFAULT.parse(new StringReader(csv))) {
                int ordinal = 0;
                for (var record : parser) {
                    long rowNumber = record.getRecordNumber();
                    if (rowNumber > properties.getMaxFragments()) {
                        throw new DocumentParsingException(
                                "CSV_ROW_LIMIT_EXCEEDED",
                                "The CSV contains more rows than the configured processing limit.",
                                false);
                    }
                    for (int columnIndex = 0; columnIndex < record.size(); columnIndex++) {
                        String value = record.get(columnIndex).strip();
                        if (value.isEmpty()) {
                            continue;
                        }
                        int columnNumber = columnIndex + 1;
                        ordinal++;
                        if (ordinal > properties.getMaxFragments()) {
                            throw new DocumentParsingException(
                                    "TOO_MANY_SOURCE_FRAGMENTS",
                                    "The CSV contains more source fragments than the configured limit.",
                                    false);
                        }
                        fragments.add(ParserSupport.fragment(
                                version,
                                "CSV",
                                "row/" + rowNumber + "/column/" + columnNumber,
                                ordinal,
                                value,
                                SourceAnchor.csvCell(Math.toIntExact(rowNumber), columnNumber),
                                Map.of(
                                        "recordNumber", Long.toString(rowNumber),
                                        "columnNumber", Integer.toString(columnNumber)),
                                properties));
                    }
                }
            }
            if (fragments.isEmpty()) {
                throw new DocumentParsingException(
                        "NO_EXTRACTABLE_CELLS", "The CSV file contains no non-empty values.", false);
            }
            return ParserSupport.parsed(
                    "CSV",
                    "commons-csv",
                    "1",
                    fragments,
                    false,
                    java.util.List.of(),
                    Map.of("rowCount", Long.toString(fragments.stream()
                            .map(fragment -> fragment.anchor().rowNumber())
                            .distinct()
                            .count())),
                    properties);
        } catch (CharacterCodingException exception) {
            throw new DocumentParsingException(
                    "INVALID_CSV_ENCODING", "The CSV file is not valid UTF-8 text.", false, exception);
        } catch (DocumentParsingException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new DocumentParsingException(
                    "MALFORMED_CSV", "The CSV file is malformed or cannot be read.", false, exception);
        }
    }
}
