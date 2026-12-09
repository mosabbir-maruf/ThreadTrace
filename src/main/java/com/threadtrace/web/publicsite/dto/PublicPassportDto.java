package com.threadtrace.web.publicsite.dto;

import com.threadtrace.application.passport.PassportModels.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record PublicPassportDto(
        String passportCode,
        int version,
        String styleCode,
        UUID shipmentId,
        Instant generatedAt,
        List<Integer> availableVersions,
        Map<String, BigDecimal> fibreComposition,
        List<JourneyStage> journey,
        List<VerifiedClaim> verifiedClaims,
        Footprint footprintPerPiece,
        List<String> careAndRepair,
        List<String> endOfLife,
        Map<String, Object> extensions,
        IntegritySummary integrity) {
    public static PublicPassportDto from(PublicPassportSnapshot snapshot) {
        return new PublicPassportDto(
                snapshot.passportCode(),
                snapshot.version(),
                snapshot.styleCode(),
                snapshot.shipmentId(),
                snapshot.generatedAt(),
                snapshot.availableVersions(),
                snapshot.fibreComposition(),
                snapshot.journey(),
                snapshot.claims(),
                snapshot.footprintPerPiece(),
                snapshot.careAndRepair(),
                snapshot.endOfLife(),
                snapshot.extensions(),
                snapshot.integrity());
    }
}
