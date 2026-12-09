package com.threadtrace.adapters.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.threadtrace.application.passport.PassportModels.*;
import com.threadtrace.application.passport.PassportRepository;
import com.threadtrace.application.passport.PublicPassportCacheStore;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class CachingPassportProxyTest {
    @Test
    void filtersExpiredClaimsOnCacheHitWithoutRepositoryAccess() throws Exception {
        PassportRepository repository = mock(PassportRepository.class);
        PublicPassportCacheStore redis = mock(PublicPassportCacheStore.class);
        ObjectMapper mapper = JsonMapper.builder().build();
        Instant now = Instant.parse("2026-06-01T00:00:00Z");
        PublicPassportSnapshot snapshot = snapshot(now);
        when(redis.get("passport:public:P-1:current")).thenReturn(Optional.of("1"));
        when(redis.get("passport:public:P-1:v:1"))
                .thenReturn(Optional.of(mapper.writeValueAsString(snapshot)));
        CachingPassportProxy proxy = new CachingPassportProxy(
                repository,
                redis,
                mapper,
                Clock.fixed(now, ZoneOffset.UTC),
                Duration.ofHours(1),
                Duration.ofMinutes(1));

        PublicPassportEnvelope result = proxy.read("P-1", null);

        assertThat(result.snapshot().claims())
                .extracting(VerifiedClaim::type)
                .containsExactly("CURRENT");
        verifyNoInteractions(repository);
    }

    private PublicPassportSnapshot snapshot(Instant now) {
        return new PublicPassportSnapshot(
                "P-1",
                1,
                "STYLE",
                UUID.randomUUID(),
                now.minusSeconds(60),
                List.of(1),
                Map.of("Cotton", BigDecimal.valueOf(100)),
                List.of(),
                List.of(
                        new VerifiedClaim(
                                "CURRENT", "Current", BigDecimal.TEN, "GRS", "1",
                                now.minusSeconds(60), now.plusSeconds(60)),
                        new VerifiedClaim(
                                "EXPIRED", "Expired", BigDecimal.TEN, "GRS", "2",
                                now.minusSeconds(120), now.minusSeconds(1))),
                new Footprint(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE),
                List.of(),
                List.of(),
                Map.of(),
                new IntegritySummary(true, "a", "b", now));
    }
}
