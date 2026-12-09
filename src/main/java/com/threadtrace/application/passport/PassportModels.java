package com.threadtrace.application.passport;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PassportModels {
    private PassportModels() {}

    public record VerifiedClaim(
            String type,
            String label,
            BigDecimal percentage,
            String certificateType,
            String certificateNumber,
            Instant validFrom,
            Instant validUntil) {}

    public record JourneyStage(String processStep, String countryCode, String month) {}

    public record Footprint(
            BigDecimal waterLitres, BigDecimal energyMegajoules, BigDecimal co2eKg) {}

    public record IntegritySummary(
            boolean verified, String upstreamRootHash, String snapshotSha256, Instant generatedAt) {}

    public record PublicPassportSnapshot(
            String passportCode,
            int version,
            String styleCode,
            UUID shipmentId,
            Instant generatedAt,
            List<Integer> availableVersions,
            Map<String, BigDecimal> fibreComposition,
            List<JourneyStage> journey,
            List<VerifiedClaim> claims,
            Footprint footprintPerPiece,
            List<String> careAndRepair,
            List<String> endOfLife,
            Map<String, Object> extensions,
            IntegritySummary integrity) {}

    public record BrandPassportSnapshot(
            PublicPassportSnapshot publicView,
            UUID brandId,
            List<String> internalSupplierIds,
            Map<String, Object> extensions) {}

    public record ConfidentialSupplier(
            UUID partyId,
            String legalName,
            String exactAddress,
            Integer workerCount,
            BigDecimal unitPrice,
            String currency) {}

    public record AuditorPassportSnapshot(
            BrandPassportSnapshot brandView,
            List<ConfidentialSupplier> suppliers,
            List<String> openFindings,
            Map<String, Object> extensions) {}

    public record BuildClaim(
            String type,
            String label,
            BigDecimal percentage,
            String certificateType,
            String certificateNumber,
            Instant validFrom,
            Instant validUntil,
            boolean ledgerEligible,
            boolean certificateActive,
            boolean supportedByCertificateType,
            boolean overclaimed,
            boolean orphanBacked,
            boolean blockingFinding) {}

    public record PassportBuildSource(
            UUID passportId,
            UUID brandId,
            String passportCode,
            int version,
            String styleCode,
            UUID shipmentId,
            UUID generatedBy,
            long sourceRevision,
            Instant generatedAt,
            Map<String, BigDecimal> fibreComposition,
            List<JourneyStage> journey,
            List<BuildClaim> claims,
            Footprint footprintPerPiece,
            List<String> careAndRepair,
            List<String> endOfLife,
            List<String> internalSupplierIds,
            List<ConfidentialSupplier> suppliers,
            List<String> openFindings,
            String upstreamRootHash) {}

    public record BuiltPassport(
            PassportBuildSource source,
            PublicPassportSnapshot publicSnapshot,
            BrandPassportSnapshot brandSnapshot,
            AuditorPassportSnapshot auditorSnapshot,
            String snapshotSha256,
            String etag,
            Instant earliestClaimExpiry) {}

    public record PassportSummary(
            String passportCode,
            UUID brandId,
            String styleCode,
            UUID shipmentId,
            int currentVersion,
            String status,
            Instant createdAt) {}

    public record PassportVersionSummary(int version, Instant generatedAt, boolean current) {}

    public record PublicPassportEnvelope(
            PublicPassportSnapshot snapshot, String etag, boolean historical) {}

    public record GeneratePassportCommand(
            UUID brandId, String passportCode, String styleCode, UUID shipmentId) {}

    public record ClaimRecalculatedEvent(UUID lotId) {}
}
