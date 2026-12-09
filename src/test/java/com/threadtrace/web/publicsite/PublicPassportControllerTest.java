package com.threadtrace.web.publicsite;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.threadtrace.application.passport.PassportModels.*;
import com.threadtrace.application.passport.PublicPassportCacheReader;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PublicPassportControllerTest {
    @Test
    void returnsNotModifiedForMatchingEtag() throws Exception {
        PublicPassportCacheReader reader = (code, version) ->
                new PublicPassportEnvelope(snapshot(), "\"etag\"", false);
        var mvc = MockMvcBuilders.standaloneSetup(new PublicPassportController(reader)).build();

        mvc.perform(get("/p/P-1.json").header("If-None-Match", "\"etag\""))
                .andExpect(status().isNotModified())
                .andExpect(header().string("ETag", "\"etag\""))
                .andExpect(header().string("Vary", "Accept"));
    }

    private PublicPassportSnapshot snapshot() {
        Instant now = Instant.parse("2026-06-01T00:00:00Z");
        return new PublicPassportSnapshot(
                "P-1",
                1,
                "STYLE",
                UUID.randomUUID(),
                now,
                List.of(1),
                Map.of("Cotton", BigDecimal.valueOf(100)),
                List.of(),
                List.of(),
                new Footprint(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                List.of(),
                List.of(),
                Map.of(),
                new IntegritySummary(true, "a", "b", now));
    }
}
