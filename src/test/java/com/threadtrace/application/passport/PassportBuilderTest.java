package com.threadtrace.application.passport;

import static org.assertj.core.api.Assertions.assertThat;

import com.threadtrace.application.passport.PassportModels.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PassportBuilderTest {
    private static final Instant NOW = Instant.parse("2026-06-01T00:00:00Z");

    @Test
    void dropsExpiredOverclaimedOrphanAndBlockingClaims() {
        PassportBuilder builder = new PassportBuilder(
                new StrictPassportValidationPolicy(), List.of(), JsonMapper.builder().build());
        var source = source(List.of(
                claim("valid", NOW.plusSeconds(60), false, false, false),
                claim("expired", NOW.minusSeconds(1), false, false, false),
                claim("overclaimed", NOW.plusSeconds(60), true, false, false),
                claim("orphan", NOW.plusSeconds(60), false, true, false),
                claim("blocked", NOW.plusSeconds(60), false, false, true)));

        assertThat(builder.build(source).publicSnapshot().claims())
                .extracting(VerifiedClaim::type)
                .containsExactly("valid");
    }

    @Test
    void contributorAddsNewFieldWithoutChangingTraceabilityRules() {
        PassportSectionContributor contributor =
                (source, extensions) -> extensions.put("repairScore", 92);
        PassportBuilder builder = new PassportBuilder(
                new StrictPassportValidationPolicy(), List.of(contributor), JsonMapper.builder().build());

        assertThat(builder.build(source(List.of())).publicSnapshot().extensions())
                .containsEntry("repairScore", 92);
    }

    private BuildClaim claim(
            String type, Instant validUntil, boolean overclaimed, boolean orphan, boolean blocking) {
        return new BuildClaim(
                type,
                type,
                BigDecimal.TEN,
                "GRS",
                "CERT",
                NOW.minusSeconds(60),
                validUntil,
                true,
                true,
                true,
                overclaimed,
                orphan,
                blocking);
    }

    private PassportBuildSource source(List<BuildClaim> claims) {
        return new PassportBuildSource(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "P-1",
                1,
                "STYLE",
                UUID.randomUUID(),
                UUID.randomUUID(),
                1,
                NOW,
                Map.of("Cotton", BigDecimal.valueOf(100)),
                List.of(),
                claims,
                new Footprint(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE),
                List.of("Care"),
                List.of("Reuse"),
                List.of(),
                List.of(),
                List.of(),
                "ab".repeat(32));
    }
}
