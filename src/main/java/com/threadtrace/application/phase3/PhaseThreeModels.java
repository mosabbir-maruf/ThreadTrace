package com.threadtrace.application.phase3;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PhaseThreeModels {
    private PhaseThreeModels() {}

    public record ProcessRule(
            String processStepCode,
            BigDecimal allowedLossRatio,
            String enforcementMode,
            String allocationMethod) {}

    public record TracePath(
            List<UUID> lotIds, List<Long> edgeIds, List<UUID> eventIds, int depth) {}

    public record TraceResult(UUID startLotId, String direction, List<TracePath> paths) {}

    public record ClaimLedgerRow(
            UUID lotId,
            String claimType,
            UUID provenanceLotId,
            UUID certificateId,
            BigDecimal quantity,
            String unitCode,
            LocalDate validUntil,
            long version,
            boolean eligible) {}

    public record ClaimSummary(String claimType, BigDecimal certifiedQuantityKg, BigDecimal percentage, boolean valid) {}

    public record ImpactRow(
            UUID lotId,
            String impactType,
            UUID provenanceEventId,
            BigDecimal amount,
            String unitCode,
            long version) {}

    public record FootprintSummary(
            UUID lotId,
            Integer pieceCount,
            Map<String, BigDecimal> totals,
            Map<String, BigDecimal> perPiece) {}

    public record ClaimSeed(String claimType, BigDecimal quantity, String unitCode) {}

    public record CreateCertificateCommand(
            UUID brandId,
            String type,
            String issuer,
            String number,
            LocalDate validFrom,
            LocalDate validTo,
            UUID partyId,
            UUID lotId,
            Map<String, Object> metadata,
            List<ClaimSeed> claims) {}

    public record QualityFinding(
            UUID id,
            UUID brandId,
            UUID lotId,
            UUID eventId,
            String type,
            String severity,
            String status,
            Map<String, Object> details,
            Instant detectedAt) {}

    public record CertificateView(
            UUID id,
            UUID brandId,
            String type,
            String issuer,
            String number,
            LocalDate validFrom,
            LocalDate validTo,
            String documentKey,
            String documentSha256,
            String status,
            UUID partyId,
            UUID lotId) {}

    public record ExpiryAlert(UUID id, UUID certificateId, String type, Instant detectedAt) {}

    public record CertificateExpiredEvent(
            UUID certificateId, UUID brandId, UUID lotId, LocalDate expiredOn) {}

    public record EmissionFactor(
            UUID id,
            String processStep,
            String code,
            String impactType,
            BigDecimal value,
            String numeratorUnit,
            String denominatorUnit,
            String regionCode) {}
}
