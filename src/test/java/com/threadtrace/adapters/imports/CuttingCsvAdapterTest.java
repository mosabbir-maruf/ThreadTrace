package com.threadtrace.adapters.imports;

import static org.assertj.core.api.Assertions.assertThat;

import com.threadtrace.application.imports.ImportModels.FieldRejection;
import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import com.threadtrace.application.imports.ImportModels.UnifiedImportRow;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class CuttingCsvAdapterTest {
    private final CuttingCsvAdapter adapter = new CuttingCsvAdapter();

    @Test
    void parsesValidCuttingRows() throws Exception {
        String csv = """
                source_lot_code,target_lot_code,input_mass_kg,output_mass_kg,piece_count,occurred_at
                FAB-01,BND-01,10.0,9.4,24,2026-12-01T08:00:00Z
                """;
        List<UnifiedImportRow> rows = adapter.parse(bytes(csv));

        assertThat(adapter.sourceType()).isEqualTo(ImportSourceType.CUTTING_CSV);
        assertThat(rows).hasSize(1);
        UnifiedImportRow row = rows.getFirst();
        assertThat(row.rowNumber()).isEqualTo(2);
        assertThat(row.parseErrors()).isEmpty();
        assertThat(row.sourceLotCodes()).containsExactly("FAB-01");
        assertThat(row.targetLotCode()).isEqualTo("BND-01");
        assertThat(row.inputQuantity()).isEqualByComparingTo(new BigDecimal("10.0"));
        assertThat(row.massKg()).isEqualByComparingTo(new BigDecimal("9.4"));
        assertThat(row.pieceCount()).isEqualTo(24);
        assertThat(row.occurredAt()).isEqualTo(Instant.parse("2026-12-01T08:00:00Z"));
    }

    @Test
    void collectsAllFieldErrorsForInvalidNumbersDatesAndMissingValues() throws Exception {
        String csv = """
                source_lot_code,target_lot_code,input_mass_kg,output_mass_kg,piece_count,occurred_at
                ,BND-02,-3,not-a-number,0,not-a-date
                """;
        List<UnifiedImportRow> rows = adapter.parse(bytes(csv));

        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().parseErrors())
                .extracting(FieldRejection::fieldName)
                .containsExactlyInAnyOrder(
                        "source_lot_code",
                        "input_mass_kg",
                        "output_mass_kg",
                        "piece_count",
                        "occurred_at");
    }

    @Test
    void reportsMissingRequiredColumns() throws Exception {
        String csv = """
                source_lot_code,unexpected_column
                FAB-01,foo
                """;
        List<UnifiedImportRow> rows = adapter.parse(bytes(csv));

        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().parseErrors())
                .extracting(FieldRejection::errorCode)
                .containsOnly("MISSING_COLUMN");
        assertThat(rows.getFirst().parseErrors())
                .extracting(FieldRejection::fieldName)
                .containsExactlyInAnyOrder(
                        "target_lot_code", "input_mass_kg", "output_mass_kg", "piece_count");
    }

    private ByteArrayInputStream bytes(String value) {
        return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
    }
}
