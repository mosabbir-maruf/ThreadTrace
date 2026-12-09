package com.threadtrace.adapters.imports;

import com.threadtrace.application.imports.ImportModels.FieldRejection;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class ImportParsingSupport {
    private ImportParsingSupport() {}

    static String normalizeHeader(String raw) {
        if (raw == null) {
            return "";
        }
        String cleaned = raw.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT);
        return cleaned.replace('-', '_').replace(' ', '_');
    }

    static String firstPresent(Map<String, String> row, String... keys) {
        for (String key : keys) {
            String value = row.get(key);
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    static BigDecimal parsePositiveDecimal(
            Map<String, String> row,
            String fieldName,
            boolean required,
            List<FieldRejection> errors,
            String... aliases) {
        String raw = firstPresent(row, aliases);
        if (raw == null) {
            if (required) {
                errors.add(new FieldRejection(
                        fieldName, "REQUIRED_FIELD", null, fieldName + " is required"));
            }
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(raw);
            if (value.signum() <= 0) {
                errors.add(new FieldRejection(
                        fieldName, "INVALID_QUANTITY", raw, fieldName + " must be greater than zero"));
                return null;
            }
            return value;
        } catch (NumberFormatException exception) {
            errors.add(new FieldRejection(
                    fieldName, "INVALID_NUMBER", raw, fieldName + " must be a valid decimal number"));
            return null;
        }
    }

    static Integer parsePositiveInteger(
            Map<String, String> row,
            String fieldName,
            boolean required,
            List<FieldRejection> errors,
            String... aliases) {
        String raw = firstPresent(row, aliases);
        if (raw == null) {
            if (required) {
                errors.add(new FieldRejection(
                        fieldName, "REQUIRED_FIELD", null, fieldName + " is required"));
            }
            return null;
        }
        try {
            BigDecimal decimal = new BigDecimal(raw);
            int value = decimal.intValueExact();
            if (value <= 0) {
                errors.add(new FieldRejection(
                        fieldName, "INVALID_PIECE_COUNT", raw, fieldName + " must be a positive integer"));
                return null;
            }
            return value;
        } catch (NumberFormatException | ArithmeticException exception) {
            errors.add(new FieldRejection(
                    fieldName, "INVALID_INTEGER", raw, fieldName + " must be a positive whole number"));
            return null;
        }
    }

    static Instant parseTimestamp(String raw, String fieldName, List<FieldRejection> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDateTime.parse(trimmed).toInstant(ZoneOffset.UTC);
            } catch (DateTimeParseException ignoredAgain) {
                try {
                    return LocalDate.parse(trimmed).atStartOfDay(ZoneOffset.UTC).toInstant();
                } catch (DateTimeParseException exception) {
                    errors.add(new FieldRejection(
                            fieldName,
                            "INVALID_TIMESTAMP",
                            trimmed,
                            fieldName + " must be an ISO-8601 timestamp or YYYY-MM-DD date"));
                    return null;
                }
            }
        }
    }
}
