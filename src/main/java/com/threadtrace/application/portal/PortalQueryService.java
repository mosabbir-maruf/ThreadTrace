package com.threadtrace.application.portal;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.integrity.CanonicalJson;
import com.threadtrace.application.integrity.EventHashCalculator;
import com.threadtrace.application.integrity.IntegrityVerificationService;
import com.threadtrace.application.lot.LotModels.ChainEntry;
import com.threadtrace.application.lot.LotModels.IntegrityReport;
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
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class PortalQueryService {
    private final LotQueryService lots;
    private final LineageQueryService lineage;
    private final TraceabilityRepository traceability;
    private final IntegrityVerificationService integrity;
    private final PortalQueryRepository portalRepository;
    private final CanonicalJson canonicalJson;
    private final EventHashCalculator hashCalculator = new EventHashCalculator();

    public PortalQueryService(
            LotQueryService lots,
            LineageQueryService lineage,
            TraceabilityRepository traceability,
            IntegrityVerificationService integrity,
            PortalQueryRepository portalRepository,
            ObjectMapper objectMapper) {
        this.lots = lots;
        this.lineage = lineage;
        this.traceability = traceability;
        this.integrity = integrity;
        this.portalRepository = portalRepository;
        this.canonicalJson = new CanonicalJson(objectMapper);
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
        IntegrityReport report = integrity.verify(BrandScope.allBrandsAuditor(), lotId);
        UUID brandId = traceability.brandOfLot(lotId);
        Set<UUID> lotsInScope = new LinkedHashSet<>(traceability.upstreamLots(brandId, lotId));
        lotsInScope.add(lotId);
        List<UUID> sortedLots = lotsInScope.stream().sorted().toList();
        Map<UUID, String> lotCodes = traceability.lotCodes(sortedLots);

        List<LotChainVerification> lotChains = new ArrayList<>();
        for (UUID currentLot : sortedLots) {
            byte[] expectedPrevious = null;
            long expectedSequence = 1;
            boolean lotValid = true;
            List<ChainEntryVerification> entries = new ArrayList<>();
            for (ChainEntry entry : traceability.chain(currentLot)) {
                List<String> issues = new ArrayList<>();
                if (entry.sequenceNo() != expectedSequence) {
                    issues.add("SEQUENCE_GAP");
                }
                if (!Arrays.equals(expectedPrevious, entry.previousHash())) {
                    issues.add("PREDECESSOR_MISMATCH");
                }
                byte[] recomputed = hashCalculator.hash(
                        currentLot,
                        entry.sequenceNo(),
                        entry.eventId(),
                        entry.eventTypeCode(),
                        entry.occurredAt(),
                        canonicalJson.canonicalize(entry.canonicalPayload()),
                        expectedPrevious);
                if (!MessageDigest.isEqual(recomputed, entry.eventHash())) {
                    issues.add("HASH_MISMATCH");
                }
                if (!issues.isEmpty()) {
                    lotValid = false;
                }
                entries.add(new ChainEntryVerification(
                        entry.sequenceNo(),
                        entry.eventId(),
                        entry.eventTypeCode(),
                        entry.occurredAt(),
                        HexFormat.of().formatHex(entry.eventHash()),
                        issues.isEmpty() ? "VALID" : String.join(", ", issues)));
                expectedPrevious = entry.eventHash();
                expectedSequence++;
            }
            lotChains.add(new LotChainVerification(
                    currentLot,
                    lotCodes.getOrDefault(currentLot, currentLot.toString()),
                    lotValid,
                    List.copyOf(entries)));
        }
        return new AuditorIntegrityView(trimmed, report, List.copyOf(lotChains));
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
