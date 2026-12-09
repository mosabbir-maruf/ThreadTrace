package com.threadtrace.application.integrity;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.lot.LotModels.ChainEntry;
import com.threadtrace.application.lot.LotModels.IntegrityFailure;
import com.threadtrace.application.lot.LotModels.IntegrityReport;
import com.threadtrace.application.lot.TraceabilityRepository;
import com.threadtrace.application.security.BrandScope;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IntegrityVerificationService {
    private static final EventHashCalculator CALCULATOR = new EventHashCalculator();

    private final TraceabilityRepository repository;
    private final CanonicalJson canonicalJson;

    public IntegrityVerificationService(
            TraceabilityRepository repository, tools.jackson.databind.ObjectMapper objectMapper) {
        this.repository = repository;
        this.canonicalJson = new CanonicalJson(objectMapper);
    }

    public record VerifiedChainEntry(
            long sequenceNo,
            UUID eventId,
            String eventTypeCode,
            Instant occurredAt,
            String storedHashHex,
            String status) {}

    public record VerifiedLotChain(
            UUID lotId, boolean valid, List<VerifiedChainEntry> entries) {}

    public record DetailedIntegrityReport(
            IntegrityReport report, List<VerifiedLotChain> lotChains) {}

    @Transactional(readOnly = true)
    public IntegrityReport verify(BrandScope scope, UUID lotId) {
        return verifyInternal(scope, lotId, false).report();
    }

    @Transactional(readOnly = true)
    public DetailedIntegrityReport verifyDetailed(BrandScope scope, UUID lotId) {
        return verifyInternal(scope, lotId, true);
    }

    private DetailedIntegrityReport verifyInternal(
            BrandScope scope, UUID lotId, boolean collectEntries) {
        UUID brandId = repository.brandOfLot(lotId);
        if (!scope.permits(brandId)) {
            throw new ResourceNotFoundException("Lot was not found");
        }
        Set<UUID> lots = repository.upstreamLots(brandId, lotId);
        lots.add(lotId);
        List<UUID> sortedLots = lots.stream().sorted().toList();
        Map<UUID, List<ChainEntry>> chainsByLot = repository.chains(sortedLots);

        ArrayList<IntegrityFailure> failures = new ArrayList<>();
        ArrayList<VerifiedLotChain> lotChains = collectEntries ? new ArrayList<>(sortedLots.size()) : null;
        Map<UUID, byte[]> latestHashes = new HashMap<>(sortedLots.size());
        HexFormat hex = HexFormat.of();
        int entriesCount = 0;

        for (UUID currentLot : sortedLots) {
            byte[] expectedPrevious = null;
            long expectedSequence = 1;
            boolean lotValid = true;
            List<ChainEntry> lotEntries = chainsByLot.getOrDefault(currentLot, List.of());
            List<VerifiedChainEntry> verifiedEntries =
                    collectEntries ? new ArrayList<>(lotEntries.size()) : null;

            for (ChainEntry entry : lotEntries) {
                entriesCount++;
                List<String> entryIssues = collectEntries ? new ArrayList<>(2) : null;
                if (entry.sequenceNo() != expectedSequence) {
                    failures.add(new IntegrityFailure(currentLot, entry.sequenceNo(), "SEQUENCE_GAP"));
                    if (entryIssues != null) entryIssues.add("SEQUENCE_GAP");
                    lotValid = false;
                }
                if (!Arrays.equals(expectedPrevious, entry.previousHash())) {
                    failures.add(new IntegrityFailure(currentLot, entry.sequenceNo(), "PREDECESSOR_MISMATCH"));
                    if (entryIssues != null) entryIssues.add("PREDECESSOR_MISMATCH");
                    lotValid = false;
                }
                String canonicalPayload = canonicalJson.canonicalize(entry.canonicalPayload());
                byte[] recomputed = CALCULATOR.hash(
                        currentLot,
                        entry.sequenceNo(),
                        entry.eventId(),
                        entry.eventTypeCode(),
                        entry.occurredAt(),
                        canonicalPayload,
                        expectedPrevious);
                if (!MessageDigest.isEqual(recomputed, entry.eventHash())) {
                    failures.add(new IntegrityFailure(currentLot, entry.sequenceNo(), "HASH_MISMATCH"));
                    if (entryIssues != null) entryIssues.add("HASH_MISMATCH");
                    lotValid = false;
                }
                if (verifiedEntries != null) {
                    verifiedEntries.add(new VerifiedChainEntry(
                            entry.sequenceNo(),
                            entry.eventId(),
                            entry.eventTypeCode(),
                            entry.occurredAt(),
                            hex.formatHex(entry.eventHash()),
                            entryIssues.isEmpty() ? "VALID" : String.join(", ", entryIssues)));
                }
                expectedPrevious = entry.eventHash();
                expectedSequence++;
            }
            if (expectedPrevious != null) {
                latestHashes.put(currentLot, expectedPrevious);
            }
            if (lotChains != null) {
                lotChains.add(new VerifiedLotChain(currentLot, lotValid, List.copyOf(verifiedEntries)));
            }
        }
        IntegrityReport report = new IntegrityReport(
                lotId,
                failures.isEmpty(),
                CALCULATOR.upstreamRoot(latestHashes),
                lots.size(),
                entriesCount,
                List.copyOf(failures));
        return new DetailedIntegrityReport(report, lotChains == null ? List.of() : List.copyOf(lotChains));
    }
}
