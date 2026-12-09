package com.threadtrace.adapters.imports;

import static com.threadtrace.adapters.imports.ImportParsingSupport.firstPresent;
import static com.threadtrace.adapters.imports.ImportParsingSupport.normalizeHeader;
import static com.threadtrace.adapters.imports.ImportParsingSupport.parsePositiveDecimal;
import static com.threadtrace.adapters.imports.ImportParsingSupport.parsePositiveInteger;
import static com.threadtrace.adapters.imports.ImportParsingSupport.parseTimestamp;

import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.exceptions.CsvValidationException;
import com.threadtrace.application.imports.ImportModels.FieldRejection;
import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import com.threadtrace.application.imports.ImportModels.UnifiedImportRow;
import com.threadtrace.application.imports.ImportSourceAdapter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class CuttingCsvAdapter implements ImportSourceAdapter {

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.CUTTING_CSV;
    }

    @Override
    public List<UnifiedImportRow> parse(InputStream input) throws IOException {
        List<UnifiedImportRow> rows = new ArrayList<>();
        try (CSVReader reader = new CSVReaderBuilder(new InputStreamReader(input, StandardCharsets.UTF_8)).build()) {
            String[] rawHeaders = readNextSafe(reader);
            if (rawHeaders == null) {
                rows.add(headerFailureRow(List.of(
                        new FieldRejection("file", "EMPTY_FILE", null, "CSV file has no header row"))));
                return rows;
            }
            List<String> headers = new ArrayList<>(rawHeaders.length);
            for (String header : rawHeaders) {
                headers.add(normalizeHeader(header));
            }
            List<FieldRejection> headerErrors = validateHeaders(headers);
            if (!headerErrors.isEmpty()) {
                rows.add(headerFailureRow(headerErrors));
                return rows;
            }

            int rowNumber = 1;
            while (true) {
                rowNumber++;
                String[] cells;
                try {
                    cells = reader.readNext();
                } catch (CsvValidationException exception) {
                    rows.add(new UnifiedImportRow(
                            rowNumber,
                            Map.of(),
                            "CUT",
                            "CUT",
                            List.of(),
                            null,
                            "CUT_BUNDLE",
                            null,
                            null,
                            null,
                            null,
                            "pieces",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            List.of(new FieldRejection(
                                    "row",
                                    "MALFORMED_CSV_ROW",
                                    null,
                                    "Malformed CSV row: " + exception.getMessage()))));
                    continue;
                }
                if (cells == null) {
                    break;
                }
                if (isBlankRow(cells)) {
                    continue;
                }
                rows.add(toUnifiedRow(rowNumber, headers, cells));
            }
        } catch (CsvValidationException exception) {
            rows.add(headerFailureRow(List.of(new FieldRejection(
                    "header",
                    "MALFORMED_CSV_HEADER",
                    null,
                    "Malformed CSV header: " + exception.getMessage()))));
        }
        return rows;
    }

    private UnifiedImportRow toUnifiedRow(int rowNumber, List<String> headers, String[] cells) {
        Map<String, String> raw = new LinkedHashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String value = i < cells.length && cells[i] != null ? cells[i].trim() : "";
            raw.put(headers.get(i), value);
        }
        List<FieldRejection> errors = new ArrayList<>();
        if (cells.length > headers.size()) {
            errors.add(new FieldRejection(
                    "row",
                    "EXTRA_COLUMNS",
                    Integer.toString(cells.length),
                    "Row has more columns than header (" + cells.length + " > " + headers.size() + ")"));
        }

        String sourceLotCode = firstPresent(raw, "source_lot_code", "fabric_lot_code");
        if (sourceLotCode == null) {
            errors.add(new FieldRejection(
                    "source_lot_code", "REQUIRED_FIELD", null, "source_lot_code is required"));
        }
        String targetLotCode = firstPresent(raw, "target_lot_code", "bundle_lot_code");
        if (targetLotCode == null) {
            errors.add(new FieldRejection(
                    "target_lot_code", "REQUIRED_FIELD", null, "target_lot_code is required"));
        }

        BigDecimal inputMassKg = parsePositiveDecimal(
                raw, "input_mass_kg", true, errors, "input_mass_kg", "input_quantity");
        BigDecimal outputMassKg = parsePositiveDecimal(
                raw, "output_mass_kg", true, errors, "output_mass_kg", "mass_kg");
        Integer pieceCount = parsePositiveInteger(
                raw, "piece_count", true, errors, "piece_count", "pieces");
        String facility = firstPresent(raw, "facility_id", "facility_name", "facility");
        String line = firstPresent(raw, "line_identifier", "production_line", "line");
        Instant occurredAt = parseTimestamp(firstPresent(raw, "occurred_at", "timestamp"), "occurred_at", errors);
        String lotKind = firstPresent(raw, "lot_kind_code");
        String unitCode = firstPresent(raw, "unit_code");

        return new UnifiedImportRow(
                rowNumber,
                Map.copyOf(raw),
                "CUT",
                "CUT",
                sourceLotCode == null ? List.of() : List.of(sourceLotCode),
                targetLotCode,
                lotKind == null ? "CUT_BUNDLE" : lotKind,
                inputMassKg,
                pieceCount == null ? null : BigDecimal.valueOf(pieceCount),
                outputMassKg,
                pieceCount,
                unitCode == null ? "pieces" : unitCode,
                facility,
                line,
                occurredAt,
                null,
                null,
                null,
                List.copyOf(errors));
    }

    private List<FieldRejection> validateHeaders(List<String> headers) {
        List<FieldRejection> errors = new ArrayList<>();
        if (!headers.contains("source_lot_code") && !headers.contains("fabric_lot_code")) {
            errors.add(new FieldRejection(
                    "source_lot_code", "MISSING_COLUMN", null, "Missing required column: source_lot_code"));
        }
        if (!headers.contains("target_lot_code") && !headers.contains("bundle_lot_code")) {
            errors.add(new FieldRejection(
                    "target_lot_code", "MISSING_COLUMN", null, "Missing required column: target_lot_code"));
        }
        if (!headers.contains("input_mass_kg") && !headers.contains("input_quantity")) {
            errors.add(new FieldRejection(
                    "input_mass_kg", "MISSING_COLUMN", null, "Missing required column: input_mass_kg"));
        }
        if (!headers.contains("output_mass_kg") && !headers.contains("mass_kg")) {
            errors.add(new FieldRejection(
                    "output_mass_kg", "MISSING_COLUMN", null, "Missing required column: output_mass_kg"));
        }
        if (!headers.contains("piece_count") && !headers.contains("pieces")) {
            errors.add(new FieldRejection(
                    "piece_count", "MISSING_COLUMN", null, "Missing required column: piece_count"));
        }
        return errors;
    }

    private UnifiedImportRow headerFailureRow(List<FieldRejection> errors) {
        return new UnifiedImportRow(
                1,
                Map.of(),
                "CUT",
                "CUT",
                List.of(),
                null,
                "CUT_BUNDLE",
                null,
                null,
                null,
                null,
                "pieces",
                null,
                null,
                null,
                null,
                null,
                null,
                List.copyOf(errors));
    }

    private String[] readNextSafe(CSVReader reader) throws IOException, CsvValidationException {
        return reader.readNext();
    }

    private boolean isBlankRow(String[] cells) {
        for (String cell : cells) {
            if (cell != null && !cell.isBlank()) {
                return false;
            }
        }
        return true;
    }
}
