package com.threadtrace.adapters.imports;

import static org.assertj.core.api.Assertions.assertThat;

import com.threadtrace.application.imports.ImportModels.FieldRejection;
import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import com.threadtrace.application.imports.ImportModels.UnifiedImportRow;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class PackingListExcelAdapterTest {
    private final PackingListExcelAdapter adapter = new PackingListExcelAdapter();

    @Test
    void parsesValidPackingAndShippingRows() throws Exception {
        byte[] workbook = workbook(
                List.of("event_type", "source_lot_codes", "target_lot_code", "piece_count", "mass_kg", "shipment_code", "occurred_at"),
                List.of(
                        List.of("PACK", "BND-01,BND-02", "CTN-01", 40, 18.5, "SHIP-01", "2026-12-01T10:00:00Z"),
                        List.of("SHIP", "CTN-01", "SHP-LOT-01", 40, 18.5, "SHIP-01", "2026-12-02")));
        List<UnifiedImportRow> rows = adapter.parse(new ByteArrayInputStream(workbook));

        assertThat(adapter.sourceType()).isEqualTo(ImportSourceType.PACKING_XLSX);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).parseErrors()).isEmpty();
        assertThat(rows.get(0).sourceLotCodes()).containsExactly("BND-01", "BND-02");
        assertThat(rows.get(0).massKg()).isEqualByComparingTo(new BigDecimal("18.5"));
        assertThat(rows.get(1).eventType()).isEqualTo("SHIP");
        assertThat(rows.get(1).shipmentCode()).isEqualTo("SHIP-01");
    }

    @Test
    void reportsInvalidNumbersDatesAndMissingShipmentCodeOnShip() throws Exception {
        byte[] workbook = workbook(
                List.of("event_type", "source_lot_codes", "target_lot_code", "piece_count", "mass_kg", "shipment_code", "occurred_at"),
                List.of(List.of("SHIP", "CTN-01", "", "bad-int", -2.5, "", "bad-date")));
        List<UnifiedImportRow> rows = adapter.parse(new ByteArrayInputStream(workbook));

        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().parseErrors())
                .extracting(FieldRejection::fieldName)
                .containsExactlyInAnyOrder(
                        "target_lot_code", "piece_count", "mass_kg", "shipment_code", "occurred_at");
    }

    @Test
    void reportsMissingColumnsAndMalformedBinaryGracefully() throws Exception {
        byte[] missingColumns = workbook(
                List.of("event_type", "target_lot_code"),
                List.of(List.of("PACK", "CTN-01")));
        List<UnifiedImportRow> missingRows = adapter.parse(new ByteArrayInputStream(missingColumns));
        assertThat(missingRows).hasSize(1);
        assertThat(missingRows.getFirst().parseErrors())
                .extracting(FieldRejection::errorCode)
                .containsOnly("MISSING_COLUMN");

        List<UnifiedImportRow> corruptRows =
                adapter.parse(new ByteArrayInputStream("not-an-xlsx".getBytes(StandardCharsets.UTF_8)));
        assertThat(corruptRows).hasSize(1);
        assertThat(corruptRows.getFirst().parseErrors())
                .extracting(FieldRejection::errorCode)
                .containsExactly("MALFORMED_XLSX");
    }

    private byte[] workbook(List<String> headers, List<List<Object>> dataRows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("PackingList");
            Row header = sheet.createRow(0);
            for (int c = 0; c < headers.size(); c++) {
                header.createCell(c).setCellValue(headers.get(c));
            }
            for (int r = 0; r < dataRows.size(); r++) {
                Row row = sheet.createRow(r + 1);
                List<Object> values = dataRows.get(r);
                for (int c = 0; c < values.size(); c++) {
                    Object value = values.get(c);
                    if (value instanceof Number num) {
                        row.createCell(c).setCellValue(num.doubleValue());
                    } else if (value != null) {
                        row.createCell(c).setCellValue(value.toString());
                    }
                }
            }
            wb.write(out);
            return out.toByteArray();
        }
    }
}
