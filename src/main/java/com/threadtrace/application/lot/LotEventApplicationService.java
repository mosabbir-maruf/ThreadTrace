package com.threadtrace.application.lot;

import com.threadtrace.application.error.CycleDetectedException;
import com.threadtrace.application.error.BusinessRuleViolationException;
import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.integrity.CanonicalJson;
import com.threadtrace.application.integrity.EventHashCalculator;
import com.threadtrace.application.lot.LotModels.ChainEntry;
import com.threadtrace.application.lot.LotModels.Edge;
import com.threadtrace.application.lot.LotModels.EventResult;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.domain.lot.LotAction;
import com.threadtrace.domain.lot.LotTransitionService;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class LotEventApplicationService {
    private static final EventHashCalculator DEFAULT_HASH_CALCULATOR = new EventHashCalculator();
    private static final LotTransitionService DEFAULT_TRANSITIONS = new LotTransitionService();

    private final TraceabilityRepository repository;
    private final CanonicalJson canonicalJson;
    private final EventHashCalculator hashCalculator;
    private final LotTransitionService transitions;
    private final Clock clock;
    private final EventRuleEngine ruleEngine;

    @Autowired
    public LotEventApplicationService(
            TraceabilityRepository repository,
            tools.jackson.databind.ObjectMapper objectMapper,
            EventRuleEngine ruleEngine) {
        this(
                repository,
                new CanonicalJson(objectMapper),
                DEFAULT_HASH_CALCULATOR,
                DEFAULT_TRANSITIONS,
                Clock.systemUTC(),
                ruleEngine);
    }

    LotEventApplicationService(
            TraceabilityRepository repository,
            CanonicalJson canonicalJson,
            EventHashCalculator hashCalculator,
            LotTransitionService transitions,
            Clock clock,
            EventRuleEngine ruleEngine) {
        this.repository = repository;
        this.canonicalJson = canonicalJson;
        this.hashCalculator = hashCalculator;
        this.transitions = transitions;
        this.clock = clock;
        this.ruleEngine = ruleEngine;
    }

    @Transactional
    public EventResult record(BrandScope scope, UUID actorId, RecordEventCommand command) {
        if (!scope.permits(command.brandId())) {
            throw new ResourceNotFoundException("Brand-scoped resource was not found");
        }
        Instant now = clock.instant();
        Instant occurredAt = command.occurredAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        command.newLots().forEach(lot -> repository.insertLot(command.brandId(), lot, now));

        LinkedHashSet<UUID> affected = new LinkedHashSet<>();
        command.links().forEach(link -> affected.add(link.lotId()));
        command.edges().forEach(edge -> {
            affected.add(edge.parentLotId());
            affected.add(edge.childLotId());
        });
        command.newLots().forEach(lot -> affected.add(lot.id()));

        Map<UUID, UUID> lotBrands = repository.brandsOfLots(affected);
        for (UUID lotId : affected) {
            UUID brand = lotBrands.get(lotId);
            if (brand == null || !brand.equals(command.brandId()) || !scope.permits(brand)) {
                throw new ResourceNotFoundException("Lot was not found");
            }
        }
        for (Edge edge : command.edges()) {
            if (repository.isReachable(command.brandId(), edge.childLotId(), edge.parentLotId())) {
                throw new CycleDetectedException(
                        "Edge " + edge.parentLotId() + " -> " + edge.childLotId() + " would create a cycle");
            }
        }

        List<UUID> sortedLots = affected.stream().sorted().toList();
        repository.lockLots(sortedLots);
        EventRuleEngine.Assessment assessment;
        try {
            assessment = ruleEngine.beforeEvent(command);
        } catch (com.threadtrace.domain.massbalance.MassBalanceViolationException exception) {
            throw new BusinessRuleViolationException(exception.getMessage(), exception);
        }
        UUID eventId = UUID.randomUUID();
        Map<String, Object> eventDocument = new LinkedHashMap<>();
        eventDocument.put("brandId", command.brandId());
        eventDocument.put("eventTypeCode", command.eventTypeCode());
        eventDocument.put("processStepCode", command.processStepCode());
        eventDocument.put("occurredAt", occurredAt);
        eventDocument.put("facilityId", command.facilityId());
        eventDocument.put("productionLineId", command.productionLineId());
        eventDocument.put("correctionOfEventId", command.correctionOfEventId());
        eventDocument.put("newLots", command.newLots());
        eventDocument.put("links", command.links());
        eventDocument.put("edges", command.edges());
        eventDocument.put("payload", command.payload());
        String canonicalPayload = canonicalJson.serialize(eventDocument);
        String storedPayload = repository.insertEvent(
                eventId,
                command.brandId(),
                command.eventTypeCode(),
                command.processStepCode(),
                occurredAt,
                command.facilityId(),
                command.productionLineId(),
                actorId,
                command.correctionOfEventId(),
                canonicalPayload);
        canonicalPayload = canonicalJson.canonicalize(storedPayload);
        repository.insertLinks(eventId, command.links());
        repository.insertEdges(eventId, command.brandId(), command.edges(), now);
        ruleEngine.afterEvent(eventId, command, assessment);

        LotAction action = LotAction.valueOf(command.eventTypeCode());
        for (UUID lotId : sortedLots) {
            String current = repository.lotState(lotId);
            try {
                repository.updateLotState(lotId, transitions.transition(current, action).code());
            } catch (com.threadtrace.domain.lot.InvalidLotTransitionException exception) {
                throw new BusinessRuleViolationException(exception.getMessage(), exception);
            }
        }

        Map<UUID, Long> sequences = new LinkedHashMap<>();
        for (UUID lotId : sortedLots) {
            ChainEntry latest = repository.latestChainEntryForUpdate(lotId).orElse(null);
            long sequence = latest == null ? 1 : latest.sequenceNo() + 1;
            byte[] previousHash = latest == null ? null : latest.eventHash();
            byte[] eventHash = hashCalculator.hash(
                    lotId,
                    sequence,
                    eventId,
                    command.eventTypeCode(),
                    occurredAt,
                    canonicalPayload,
                    previousHash);
            repository.appendChain(lotId, sequence, eventId, previousHash, eventHash);
            sequences.put(lotId, sequence);
        }
        return new EventResult(eventId, Map.copyOf(sequences));
    }
}
