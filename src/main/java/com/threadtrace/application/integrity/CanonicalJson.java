package com.threadtrace.application.integrity;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.ObjectMapper;

public final class CanonicalJson {
    private final ObjectMapper objectMapper;

    public CanonicalJson(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String serialize(Object value) {
        StringBuilder output = new StringBuilder();
        write(value, output);
        return output.toString();
    }

    public String canonicalize(String json) {
        try {
            return serialize(objectMapper.readValue(json, Object.class));
        } catch (Exception exception) {
            throw new IllegalArgumentException("Unable to canonicalize JSON document", exception);
        }
    }

    @SuppressWarnings("unchecked")
    private void write(Object value, StringBuilder output) {
        if (value == null) {
            output.append("null");
        } else if (value instanceof String || value instanceof Character || value instanceof java.util.UUID) {
            writeString(value.toString(), output);
        } else if (value instanceof Instant instant) {
            writeString(DateTimeFormatter.ISO_INSTANT.format(instant), output);
        } else if (value instanceof OffsetDateTime time) {
            writeString(DateTimeFormatter.ISO_INSTANT.format(time.toInstant()), output);
        } else if (value instanceof ZonedDateTime time) {
            writeString(DateTimeFormatter.ISO_INSTANT.format(time.toInstant()), output);
        } else if (value instanceof BigDecimal decimal) {
            BigDecimal normalized = decimal.signum() == 0 ? BigDecimal.ZERO : decimal.stripTrailingZeros();
            output.append(normalized.toPlainString());
        } else if (value instanceof BigInteger || value instanceof Byte || value instanceof Short
                || value instanceof Integer || value instanceof Long) {
            output.append(value);
        } else if (value instanceof Float || value instanceof Double) {
            BigDecimal normalized = new BigDecimal(value.toString()).stripTrailingZeros();
            output.append(normalized.toPlainString());
        } else if (value instanceof Boolean bool) {
            output.append(bool);
        } else if (value instanceof Map<?, ?> map) {
            output.append('{');
            TreeMap<String, Object> sorted = new TreeMap<>();
            map.forEach((key, item) -> sorted.put(String.valueOf(key), item));
            boolean first = true;
            for (Map.Entry<String, Object> entry : sorted.entrySet()) {
                if (!first) {
                    output.append(',');
                }
                first = false;
                writeString(entry.getKey(), output);
                output.append(':');
                write(entry.getValue(), output);
            }
            output.append('}');
        } else if (value instanceof Collection<?> collection) {
            output.append('[');
            boolean first = true;
            for (Object item : collection) {
                if (!first) {
                    output.append(',');
                }
                first = false;
                write(item, output);
            }
            output.append(']');
        } else if (value.getClass().isArray()) {
            write(java.util.Arrays.asList((Object[]) value), output);
        } else {
            Map<String, Object> converted = objectMapper.convertValue(value, Map.class);
            write(converted, output);
        }
    }

    private void writeString(String value, StringBuilder output) {
        try {
            output.append(objectMapper.writeValueAsString(value));
        } catch (Exception exception) {
            throw new IllegalArgumentException("Unable to canonicalize JSON string", exception);
        }
    }
}
