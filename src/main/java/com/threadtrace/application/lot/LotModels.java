package com.threadtrace.application.lot;

import com.threadtrace.domain.shared.Confidential;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class LotModels {
    private LotModels() {}

    public record LotDraft(
            UUID id,
            String lotCode,
            String lotKindCode,
            UUID ownerPartyId,
            UUID facilityId,
            BigDecimal quantity,
            String unitCode,
            BigDecimal massKg,
            Integer pieceCount,
            @Confidential BigDecimal unitPrice,
            @Confidential String currency,
            Map<String, Object> materialAttributes) {}

    public record LotLink(
            UUID lotId,
            String role,
            BigDecimal quantity,
            String unitCode,
            BigDecimal massKg,
            Integer pieceCount) {}

    public record Edge(
            UUID parentLotId,
            UUID childLotId,
            BigDecimal transferredQuantity,
            String unitCode,
            BigDecimal transferredMassKg,
            Integer transferredPieceCount,
            BigDecimal allocationRatio) {}

    public record RecordEventCommand(
            UUID brandId,
            String eventTypeCode,
            String processStepCode,
            Instant occurredAt,
            UUID facilityId,
            UUID productionLineId,
            UUID correctionOfEventId,
            List<LotDraft> newLots,
            List<LotLink> links,
            List<Edge> edges,
            Map<String, Object> payload) {}

    public record EventResult(UUID eventId, Map<UUID, Long> chainSequences) {}

    public record LotView(
            UUID id,
            UUID brandId,
            String lotCode,
            String lotKindCode,
            UUID ownerPartyId,
            UUID facilityId,
            String lifecycleStateCode,
            BigDecimal quantity,
            String unitCode,
            BigDecimal massKg,
            Integer pieceCount,
            @Confidential BigDecimal unitPrice,
            @Confidential String currency,
            Map<String, Object> materialAttributes,
            Instant createdAt) {}

    public record ChainEntry(
            UUID lotId,
            long sequenceNo,
            UUID eventId,
            byte[] previousHash,
            byte[] eventHash,
            String eventTypeCode,
            Instant occurredAt,
            String canonicalPayload) {}

    public record IntegrityFailure(UUID lotId, long sequenceNo, String reason) {}

    public record IntegrityReport(
            UUID requestedLotId,
            boolean valid,
            String upstreamRootHash,
            int lotsVerified,
            int entriesVerified,
            List<IntegrityFailure> failures) {}
}
