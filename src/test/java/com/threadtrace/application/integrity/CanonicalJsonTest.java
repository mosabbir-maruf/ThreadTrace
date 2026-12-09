package com.threadtrace.application.integrity;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CanonicalJsonTest {
    private final CanonicalJson canonical = new CanonicalJson(JsonMapper.builder().build());

    @Test
    void keyOrderDoesNotChangeCanonicalDocument() {
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("z", "last");
        first.put("a", Map.of("two", 2, "one", 1));
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("a", Map.of("one", 1, "two", 2));
        second.put("z", "last");

        assertThat(canonical.serialize(first)).isEqualTo(canonical.serialize(second));
        assertThat(canonical.serialize(first)).isEqualTo("{\"a\":{\"one\":1,\"two\":2},\"z\":\"last\"}");
    }

    @Test
    void decimalScaleDoesNotChangeCanonicalDocument() {
        assertThat(canonical.serialize(Map.of("quantity", new BigDecimal("10.0"))))
                .isEqualTo(canonical.serialize(Map.of("quantity", new BigDecimal("10.00"))))
                .isEqualTo("{\"quantity\":10}");
    }
}
