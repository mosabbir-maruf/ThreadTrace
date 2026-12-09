package com.threadtrace.application.portal;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.integrity.IntegrityVerificationService;
import com.threadtrace.application.integrity.IntegrityVerificationService.DetailedIntegrityReport;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.lot.LotQueryService;
import com.threadtrace.application.lot.TraceabilityRepository;
import com.threadtrace.application.phase3.LineageQueryService;
import com.threadtrace.application.phase3.PhaseThreeModels.TracePath;
import com.threadtrace.application.phase3.PhaseThreeModels.TraceResult;
import com.threadtrace.application.portal.PortalModels.AuditorIntegrityView;
import com.threadtrace.application.portal.PortalModels.BrandTraceView;
import com.threadtrace.application.portal.PortalModels.ChainEntryVerification;
import com.threadtrace.application.portal.PortalModels.EvidenceDashboardView;
import com.threadtrace.application.portal.PortalModels.LotChainVerification;
import com.threadtrace.application.security.BrandScope;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PortalQueryService {
    private final LotQueryService lots;
    private final LineageQueryService lineage;
    private final TraceabilityRepository traceability;
    private final IntegrityVerificationService integrity;
    private final PortalQueryRepository portalRepository;

    public PortalQueryService(
            LotQueryService lots,
            LineageQueryService lineage,
            TraceabilityRepository traceability,
            IntegrityVerificationService integrity,
            PortalQueryRepository portalRepository) {
        this.lots = lots;
        this.lineage = lineage;
        this.traceability = traceability;
        this.integrity = integrity;
        this.portalRepository = portalRepository;
    }

    @Transactional(readOnly = true)
    public BrandTraceView traceForBrand(
            BrandScope scope, UUID lotId, String lotCode, String direction, int depth) {
        LotView focus = lotId != null
                ? lots.get(scope, lotId)
                : lots.getByCode(scope, lotCode);
        String safeDirection = "forward".equalsIgnoreCase(direction) ? "forward" : "backward";
        int clampedDepth = Math.max(1, Math.min(6, depth));
        TraceResult trace = lineage.trace(scope, focus.id(), safeDirection, clampedDepth);
        Set<UUID> allLots = new LinkedHashSet<>();
        allLots.add(focus.id());
        Set<UUID> allEvents = new LinkedHashSet<>();
        for (TracePath path : trace.paths()) {
            allLots.addAll(path.lotIds());
            allEvents.addAll(path.eventIds());
        }
        Map<UUID, String> lotCodes = traceability.lotCodes(allLots);
        Map<UUID, String> processSteps = traceability.eventProcessSteps(allEvents);
        return new BrandTraceView(focus, trace, lotCodes, processSteps);
    }

    @Transactional(readOnly = true)
    public AuditorIntegrityView verifyIntegrity(String query) {
        String trimmed = query.trim();
        UUID lotId = resolveLotOrPassport(trimmed);
        DetailedIntegrityReport detailed = integrity.verifyDetailed(BrandScope.allBrandsAuditor(), lotId);
        List<UUID> lotIds = detailed.lotChains().stream()
                .map(IntegrityVerificationService.VerifiedLotChain::lotId)
                .toList();
        Map<UUID, String> lotCodes = traceability.lotCodes(lotIds);
        List<LotChainVerification> lotChains = detailed.lotChains().stream()
                .map(chain -> new LotChainVerification(
                        chain.lotId(),
                        lotCodes.getOrDefault(chain.lotId(), chain.lotId().toString()),
                        chain.valid(),
                        chain.entries().stream()
                                .map(entry -> new ChainEntryVerification(
                                        entry.sequenceNo(),
                                        entry.eventId(),
                                        entry.eventTypeCode(),
                                        entry.occurredAt(),
                                        entry.storedHashHex(),
                                        entry.status()))
                                .toList()))
                .toList();
        return new AuditorIntegrityView(trimmed, detailed.report(), lotChains);
    }

    @Transactional(readOnly = true)
    public EvidenceDashboardView evidenceDashboard(int page, int size) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        return new EvidenceDashboardView(
                portalRepository.expiryBuckets(today),
                portalRepository.certificatesWithClaimCounts(page, size));
    }

    private UUID resolveLotOrPassport(String trimmed) {
        try {
            return UUID.fromString(trimmed);
        } catch (IllegalArgumentException ignored) {
            return portalRepository
                    .findShipmentIdByPassportCode(trimmed)
                    .orElseThrow(() -> new ResourceNotFoundException("Passport or lot was not found"));
        }
    }
}
