package com.threadtrace.web.publicsite.dto;

import com.threadtrace.application.passport.PassportModels.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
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

    public static String stageLabel(String processStep) {
        if (processStep == null || processStep.isBlank()) {
            return "";
        }
        return switch (processStep) {
            case "RECEIVE" -> "Raw Material Receipt";
            case "CUT" -> "Cutting";
            case "SEW" -> "Sewing";
            case "WASH_DYE" -> "Wash & Dye";
            case "FINISH" -> "Finishing";
            case "PACK" -> "Packing";
            case "SHIP" -> "Shipment";
            default -> {
                String[] parts = processStep.toLowerCase(Locale.ROOT).split("_");
                var out = new StringBuilder();
                for (String part : parts) {
                    if (part.isEmpty()) continue;
                    if (!out.isEmpty()) out.append(' ');
                    out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
                }
                yield out.toString();
            }
        };
    }

    public static String shortShipmentRef(UUID shipmentId) {
        if (shipmentId == null) {
            return "SHP-UNSPECIFIED";
        }
        String raw = shipmentId.toString();
        return "SHP-" + raw.substring(raw.length() - 8).toUpperCase(Locale.ROOT);
    }

    public static BigDecimal totalFibre(Map<String, BigDecimal> composition) {
        if (composition == null || composition.isEmpty()) {
            return BigDecimal.valueOf(100);
        }
        BigDecimal sum = composition.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.signum() <= 0 ? BigDecimal.valueOf(100) : sum;
    }
}
