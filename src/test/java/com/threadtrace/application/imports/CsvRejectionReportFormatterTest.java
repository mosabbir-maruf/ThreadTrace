package com.threadtrace.application.imports;

import static org.assertj.core.api.Assertions.assertThat;

import com.threadtrace.application.imports.ImportModels.ImportRejectionView;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CsvRejectionReportFormatterTest {

    @Test
    void escapesCsvAndNeutralizesSpreadsheetFormulaInjection() {
        UUID jobId = UUID.randomUUID();
        List<ImportRejectionView> rejections = List.of(
                new ImportRejectionView(
                        UUID.randomUUID(),
                        jobId,
                        2,
                        "target_lot_code",
                        "INVALID_VALUE",
                        "=cmd|'/C calc'!A0",
                        "Formula prefix, \"must\" be escaped",
                        Map.of()),
                new ImportRejectionView(
                        UUID.randomUUID(),
                        jobId,
                        3,
                        "mass_kg",
                        "INVALID_QUANTITY",
                        "+SUM(A1:A2)",
                        "-1*2",
                        Map.of()),
                new ImportRejectionView(
                        UUID.randomUUID(),
                        jobId,
                        4,
                        "notes",
                        "INVALID",
                        "@HYPERLINK(\"http://evil\")",
                        "\t=1+1",
                        Map.of()));

        String csv = CsvRejectionReportFormatter.format(rejections);

        assertThat(csv).startsWith("row_number,field_name,error_code,rejected_value,message\n");
        assertThat(csv)
                .contains("'=cmd|'/C calc'!A0")
                .contains("\"Formula prefix, \"\"must\"\" be escaped\"")
                .contains("'+SUM(A1:A2)")
                .contains("'-1*2")
                .contains("'@HYPERLINK(\"\"http://evil\"\")")
                .contains("'\t=1+1");
    }
}
