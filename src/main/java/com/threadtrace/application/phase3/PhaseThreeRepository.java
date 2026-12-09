package com.threadtrace.application.phase3;

import com.threadtrace.application.phase3.PhaseThreeModels.*;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PhaseThreeRepository {
    Optional<ProcessRule> activeRule(String processStep, Instant at);

    void addFinding(UUID brandId, UUID lotId, UUID eventId, String type, String severity, Object details);

    List<TracePath> trace(UUID brandId, UUID lotId, boolean forward, int maxDepth);

    List<ClaimLedgerRow> claims(Collection<UUID> lotIds);

    void insertClaim(ClaimLedgerRow row);

    void invalidateClaims(UUID certificateId);

    boolean certificateSupportsClaim(String certificateType, String claimType);

    List<ImpactRow> impacts(Collection<UUID> lotIds);

    void insertImpact(ImpactRow row);

    void insertProcessImpact(UUID eventId, EmissionFactor factor, BigDecimal amount, Object inputs);

    List<EmissionFactor> factors(String processStep, Instant at);

    boolean reachesRegisteredSource(UUID brandId, UUID lotId);

    PageResult<QualityFinding> findings(BrandScope scope, String type, String severity, int page, int size);

    UUID insertCertificate(
            UUID brandId,
            String type,
            String issuer,
            String number,
            LocalDate validFrom,
            LocalDate validTo,
            String key,
            String sha256,
            Object metadata,
            UUID partyId,
            UUID lotId);

    PageResult<CertificateView> certificates(BrandScope scope, int page, int size);

    CertificateView certificate(BrandScope scope, UUID id);

    List<CertificateView> certificatesDue(LocalDate through);

    void markCertificateExpired(UUID id);

    void addExpiryAlert(UUID certificateId, String type);

    PageResult<ExpiryAlert> alerts(BrandScope scope, int page, int size);

    void createCertificateType(String code, String name, List<String> claimCodes);

    void createClaimType(String code, String name, String publicLabel);

    void createProcessStep(String code, String name, int sequence);

    UUID createFactor(EmissionFactor factor, LocalDate validFrom);

    UUID createRule(ProcessRule rule, String ruleCode, Instant validFrom);
}
