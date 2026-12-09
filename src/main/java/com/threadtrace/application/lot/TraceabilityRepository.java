package com.threadtrace.application.lot;

import com.threadtrace.application.lot.LotModels.ChainEntry;
import com.threadtrace.application.lot.LotModels.Edge;
import com.threadtrace.application.lot.LotModels.LotDraft;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface TraceabilityRepository {
    void insertLot(UUID brandId, LotDraft draft, Instant createdAt);

    Optional<LotView> findLot(BrandScope scope, UUID lotId);

    Optional<LotView> findLotByCode(BrandScope scope, String lotCode);

    PageResult<LotView> listLots(BrandScope scope, int page, int size);

    PageResult<LotView> searchLots(BrandScope scope, String query, int page, int size);

    void lockLots(List<UUID> sortedLotIds);

    boolean isReachable(UUID brandId, UUID startLotId, UUID targetLotId);

    String insertEvent(
            UUID eventId,
            UUID brandId,
            String eventType,
            String processStep,
            Instant occurredAt,
            UUID facilityId,
            UUID productionLineId,
            UUID actorId,
            UUID correctionOf,
            String canonicalPayload);

    void insertLinks(UUID eventId, Collection<LotLink> links);

    void insertEdges(UUID eventId, UUID brandId, Collection<Edge> edges, Instant createdAt);

    String lotState(UUID lotId);

    void updateLotState(UUID lotId, String state);

    Optional<ChainEntry> latestChainEntryForUpdate(UUID lotId);

    void appendChain(UUID lotId, long sequence, UUID eventId, byte[] previousHash, byte[] eventHash);

    List<ChainEntry> chain(UUID lotId);

    Map<UUID, List<ChainEntry>> chains(Collection<UUID> lotIds);

    Set<UUID> upstreamLots(UUID brandId, UUID lotId);

    UUID brandOfLot(UUID lotId);

    Map<UUID, UUID> brandsOfLots(Collection<UUID> lotIds);

    boolean brandHasAccess(String username, UUID brandId);

    List<UUID> brandIdsForUser(String username);

    Map<UUID, String> lotCodes(Collection<UUID> lotIds);

    Map<UUID, String> eventProcessSteps(Collection<UUID> eventIds);
}
