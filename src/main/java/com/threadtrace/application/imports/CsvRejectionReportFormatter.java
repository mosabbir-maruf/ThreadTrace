package com.threadtrace.application.imports;

import com.threadtrace.application.imports.ImportModels.ImportRejectionView;
import java.util.List;

public final class CsvRejectionReportFormatter {
    private static final String HEADER = "row_number,field_name,error_code,rejected_value,message\n";

    private CsvRejectionReportFormatter() {}

    public static String format(List<ImportRejectionView> rejections) {
        StringBuilder out = new StringBuilder(HEADER);
        for (ImportRejectionView rejection : rejections) {
            out.append(rejection.rowNumber())
                    .append(',')
                    .append(formatCell(rejection.fieldName()))
                    .append(',')
                    .append(formatCell(rejection.errorCode()))
                    .append(',')
                    .append(formatCell(rejection.rejectedValue()))
                    .append(',')
                    .append(formatCell(rejection.message()))
                    .append('\n');
        }
        return out.toString();
    }

    public static String neutralizeFormula(String value) {
        if (value == null || value.isEmpty()) {
            return value == null ? "" : value;
        }
        String stripped = value.stripLeading();
        if (isFormulaStart(value.charAt(0)) || (!stripped.isEmpty() && isFormulaStart(stripped.charAt(0)))) {
            return "'" + value;
        }
        return value;
    }

    static String formatCell(String value) {
        String neutralized = neutralizeFormula(value);
        boolean needsQuotes = neutralized.indexOf(',') >= 0
                || neutralized.indexOf('"') >= 0
                || neutralized.indexOf('\n') >= 0
                || neutralized.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return neutralized;
        }
        return "\"" + neutralized.replace("\"", "\"\"") + "\"";
    }

    private static boolean isFormulaStart(char ch) {
        return ch == '=' || ch == '+' || ch == '-' || ch == '@' || ch == '\t' || ch == '\r';
    }
}
