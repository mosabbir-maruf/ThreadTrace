package com.threadtrace.adapters.imports;

import static com.threadtrace.adapters.imports.ImportParsingSupport.firstPresent;
import static com.threadtrace.adapters.imports.ImportParsingSupport.normalizeHeader;
import static com.threadtrace.adapters.imports.ImportParsingSupport.parsePositiveDecimal;
import static com.threadtrace.adapters.imports.ImportParsingSupport.parsePositiveInteger;
import static com.threadtrace.adapters.imports.ImportParsingSupport.parseTimestamp;

import com.threadtrace.application.imports.ImportModels.FieldRejection;
import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import com.threadtrace.application.imports.ImportModels.UnifiedImportRow;
import com.threadtrace.application.imports.ImportSourceAdapter;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

@Component
public class PackingListExcelAdapter implements ImportSourceAdapter {

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.PACKING_XLSX;
    }

    @Override
    public List<UnifiedImportRow> parse(InputStream input) throws IOException {
        List<UnifiedImportRow> rows = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(input)) {
            if (workbook.getNumberOfSheets() == 0) {
                rows.add(headerFailureRow(List.of(
                        new FieldRejection("file", "EMPTY_WORKBOOK", null, "Workbook contains no sheets"))));
                return rows;
            }
            Sheet sheet = workbook.getSheetAt(0);
            int firstRowNum = sheet.getFirstRowNum();
            Row headerRow = sheet.getRow(firstRowNum);
            if (headerRow == null) {
                rows.add(headerFailureRow(List.of(
                        new FieldRejection("file", "EMPTY_SHEET", null, "Sheet has no header row"))));
                return rows;
            }
            int columnCount = headerRow.getLastCellNum();
            if (columnCount <= 0) {
                rows.add(headerFailureRow(List.of(
                        new FieldRejection("file", "EMPTY_HEADER", null, "Header row is empty"))));
                return rows;
            }
            List<String> headers = new ArrayList<>(columnCount);
            for (int col = 0; col < columnCount; col++) {
                headers.add(normalizeHeader(cellAsString(headerRow.getCell(col))));
            }
            List<FieldRejection> headerErrors = validateHeaders(headers);
            if (!headerErrors.isEmpty()) {
                rows.add(headerFailureRow(headerErrors));
                return rows;
            }

            for (int r = firstRowNum + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isBlankRow(row, columnCount)) {
                    continue;
                }
                rows.add(toUnifiedRow(r + 1, headers, row));
            }
        } catch (IOException | RuntimeException exception) {
            rows.add(headerFailureRow(List.of(new FieldRejection(
                    "file",
                    "MALFORMED_XLSX",
                    null,
                    "Invalid Excel workbook: " + exception.getMessage()))));
        }
        return rows;
    }

    private UnifiedImportRow toUnifiedRow(int rowNumber, List<String> headers, Row row) {
        Map<String, String> raw = new LinkedHashMap<>();
        List<FieldRejection> errors = new ArrayList<>();
        Instant excelDate = null;

        for (int col = 0; col < headers.size(); col++) {
            String key = headers.get(col);
            Cell cell = row.getCell(col);
            if ((key.equals("occurred_at") || key.equals("timestamp")) && isDateCell(cell)) {
                excelDate = cell.getLocalDateTimeCellValue().toInstant(ZoneOffset.UTC);
                raw.put(key, excelDate.toString());
            } else {
                raw.put(key, cellAsString(cell));
            }
        }

        String rawEventType = firstPresent(raw, "event_type", "process_step");
        String eventType = rawEventType == null ? "PACK" : rawEventType.toUpperCase(Locale.ROOT);
        if (!eventType.equals("PACK") && !eventType.equals("SHIP")) {
            errors.add(new FieldRejection(
                    "event_type",
                    "INVALID_EVENT_TYPE",
                    rawEventType,
                    "event_type must be PACK or SHIP"));
        }

        String rawSources = firstPresent(raw, "source_lot_codes", "source_lot_code");
        List<String> sourceLotCodes = rawSources == null
                ? List.of()
                : Arrays.stream(rawSources.split("[,;]"))
                        .map(String::trim)
                        .filter(value -> !value.isEmpty())
                        .toList();
        if (sourceLotCodes.isEmpty()) {
            errors.add(new FieldRejection(
                    "source_lot_codes", "REQUIRED_FIELD", rawSources, "source_lot_codes is required"));
        }

        String targetLotCode = firstPresent(raw, "target_lot_code", "carton_lot_code");
        if (targetLotCode == null) {
            errors.add(new FieldRejection(
                    "target_lot_code", "REQUIRED_FIELD", null, "target_lot_code is required"));
        }

        Integer pieceCount = parsePositiveInteger(
                raw, "piece_count", true, errors, "piece_count", "quantity", "pieces");
        BigDecimal massKg = parsePositiveDecimal(
                raw, "mass_kg", true, errors, "mass_kg", "output_mass_kg");
        BigDecimal outputQuantity = parsePositiveDecimal(
                raw, "quantity", false, errors, "quantity");
        if (outputQuantity == null && pieceCount != null) {
            outputQuantity = BigDecimal.valueOf(pieceCount);
        }

        String shipmentCode = firstPresent(raw, "shipment_code");
        if ("SHIP".equals(eventType) && shipmentCode == null) {
            errors.add(new FieldRejection(
                    "shipment_code", "REQUIRED_FIELD", null, "shipment_code is required for SHIP events"));
        }

        Instant occurredAt = excelDate != null
                ? excelDate
                : parseTimestamp(firstPresent(raw, "occurred_at", "timestamp"), "occurred_at", errors);

        String facility = firstPresent(raw, "facility_id", "facility_name", "facility");
        String line = firstPresent(raw, "line_identifier", "production_line", "line");
        String unitCode = firstPresent(raw, "unit_code");
        String lotKind = firstPresent(raw, "lot_kind_code");
        String destinationCountry = firstPresent(raw, "destination_country");
        String buyerReference = firstPresent(raw, "buyer_reference");

        return new UnifiedImportRow(
                rowNumber,
                Map.copyOf(raw),
                eventType,
                eventType,
                sourceLotCodes,
                targetLotCode,
                lotKind == null ? ("SHIP".equals(eventType) ? "SHIPMENT_CARTON" : "CARTON") : lotKind,
                null,
                outputQuantity,
                massKg,
                pieceCount,
                unitCode == null ? "cartons" : unitCode,
                facility,
                line,
                occurredAt,
                shipmentCode,
                destinationCountry,
                buyerReference,
                List.copyOf(errors));
    }

    private List<FieldRejection> validateHeaders(List<String> headers) {
        List<FieldRejection> errors = new ArrayList<>();
        if (!headers.contains("source_lot_codes") && !headers.contains("source_lot_code")) {
            errors.add(new FieldRejection(
                    "source_lot_codes", "MISSING_COLUMN", null, "Missing required column: source_lot_codes"));
        }
        if (!headers.contains("target_lot_code") && !headers.contains("carton_lot_code")) {
            errors.add(new FieldRejection(
                    "target_lot_code", "MISSING_COLUMN", null, "Missing required column: target_lot_code"));
        }
        if (!headers.contains("piece_count") && !headers.contains("quantity") && !headers.contains("pieces")) {
            errors.add(new FieldRejection(
                    "piece_count", "MISSING_COLUMN", null, "Missing required column: piece_count"));
        }
        if (!headers.contains("mass_kg") && !headers.contains("output_mass_kg")) {
            errors.add(new FieldRejection(
                    "mass_kg", "MISSING_COLUMN", null, "Missing required column: mass_kg"));
        }
        return errors;
    }

    private UnifiedImportRow headerFailureRow(List<FieldRejection> errors) {
        return new UnifiedImportRow(
                1,
                Map.of(),
                "PACK",
                "PACK",
                List.of(),
                null,
                "CARTON",
                null,
                null,
                null,
                null,
                "cartons",
                null,
                null,
                null,
                null,
                null,
                null,
                List.copyOf(errors));
    }

    private boolean isDateCell(Cell cell) {
        return cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell);
    }

    private String cellAsString(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType()
                : cell.getCellType();
        return switch (type) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> DateUtil.isCellDateFormatted(cell)
                    ? cell.getLocalDateTimeCellValue().toInstant(ZoneOffset.UTC).toString()
                    : BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
            case BOOLEAN -> Boolean.toString(cell.getBooleanCellValue());
            default -> "";
        };
    }

    private boolean isBlankRow(Row row, int columnCount) {
        for (int col = 0; col < columnCount; col++) {
            if (!cellAsString(row.getCell(col)).isBlank()) {
                return false;
            }
        }
        return true;
    }
}
