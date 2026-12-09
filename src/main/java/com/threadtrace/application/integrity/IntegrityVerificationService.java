package com.threadtrace.application.integrity;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.lot.LotModels.ChainEntry;
import com.threadtrace.application.lot.LotModels.IntegrityFailure;
import com.threadtrace.application.lot.LotModels.IntegrityReport;
import com.threadtrace.application.lot.TraceabilityRepository;
import com.threadtrace.application.security.BrandScope;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IntegrityVerificationService {
    private final TraceabilityRepository repository;
    private final EventHashCalculator calculator = new EventHashCalculator();
    private final CanonicalJson canonicalJson;

    public IntegrityVerificationService(
            TraceabilityRepository repository, tools.jackson.databind.ObjectMapper objectMapper) {
        this.repository = repository;
        this.canonicalJson = new CanonicalJson(objectMapper);
    }

    @Transactional(readOnly = true)
    public IntegrityReport verify(BrandScope scope, UUID lotId) {
        UUID brandId = repository.brandOfLot(lotId);
        if (!scope.permits(brandId)) {
            throw new ResourceNotFoundException("Lot was not found");
        }
        Set<UUID> lots = repository.upstreamLots(brandId, lotId);
        lots.add(lotId);
        ArrayList<IntegrityFailure> failures = new ArrayList<>();
        Map<UUID, byte[]> latestHashes = new HashMap<>();
        int entries = 0;
        for (UUID currentLot : lots.stream().sorted().toList()) {
            byte[] expectedPrevious = null;
            long expectedSequence = 1;
            for (ChainEntry entry : repository.chain(currentLot)) {
                entries++;
                if (entry.sequenceNo() != expectedSequence) {
                    failures.add(new IntegrityFailure(currentLot, entry.sequenceNo(), "SEQUENCE_GAP"));
                }
                if (!Arrays.equals(expectedPrevious, entry.previousHash())) {
                    failures.add(new IntegrityFailure(currentLot, entry.sequenceNo(), "PREDECESSOR_MISMATCH"));
                }
                String canonicalPayload = canonicalizeStoredPayload(entry.canonicalPayload());
                byte[] recomputed = calculator.hash(
                        currentLot,
                        entry.sequenceNo(),
                        entry.eventId(),
                        entry.eventTypeCode(),
                        entry.occurredAt(),
                        canonicalPayload,
                        expectedPrevious);
                if (!MessageDigest.isEqual(recomputed, entry.eventHash())) {
                    failures.add(new IntegrityFailure(currentLot, entry.sequenceNo(), "HASH_MISMATCH"));
                }
                expectedPrevious = entry.eventHash();
                expectedSequence++;
            }
            if (expectedPrevious != null) {
                latestHashes.put(currentLot, expectedPrevious);
            }
        }
        return new IntegrityReport(
                lotId,
                failures.isEmpty(),
                calculator.upstreamRoot(latestHashes),
                lots.size(),
                entries,
                List.copyOf(failures));
    }

    private String canonicalizeStoredPayload(String payload) {
        return canonicalJson.canonicalize(payload);
    }
}
