package com.threadtrace.application.phase3;

import com.threadtrace.application.lot.EventRuleEngine;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import com.threadtrace.application.phase3.PhaseThreeModels.*;
import com.threadtrace.domain.allocation.AllocationStrategy;
import com.threadtrace.domain.allocation.MassAllocationStrategy;
import com.threadtrace.domain.allocation.PieceCountAllocationStrategy;
import com.threadtrace.domain.massbalance.BlockingPolicy;
import com.threadtrace.domain.massbalance.FlaggingPolicy;
import com.threadtrace.domain.massbalance.MassBalanceAssessment;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class TransformationRuleService implements EventRuleEngine {
    private static final BlockingPolicy BLOCKING_POLICY = new BlockingPolicy();
    private static final FlaggingPolicy FLAGGING_POLICY = new FlaggingPolicy();
    private static final MassAllocationStrategy MASS_STRATEGY = new MassAllocationStrategy();
    private static final PieceCountAllocationStrategy PIECE_STRATEGY = new PieceCountAllocationStrategy();

    private final PhaseThreeRepository repository;

    public TransformationRuleService(PhaseThreeRepository repository) {
        this.repository = repository;
    }

    @Override
    public Assessment beforeEvent(RecordEventCommand command) {
        if (command.eventTypeCode().equals("RECEIVE") || command.eventTypeCode().equals("CORRECT")) {
            return Assessment.none();
        }
        BigDecimal input = mass(command.links(), "INPUT");
        BigDecimal output = mass(command.links(), "OUTPUT");
        if (input.signum() <= 0 || output.signum() < 0) {
            return Assessment.none();
        }
        ProcessRule rule = resolveRule(command);
        BigDecimal loss = BigDecimal.ONE.subtract(output.divide(input, 12, RoundingMode.HALF_UP));
        MassBalanceAssessment assessment =
                new MassBalanceAssessment(input, output, loss, rule.allowedLossRatio());
        if (rule.enforcementMode().equals("BLOCK")) {
            BLOCKING_POLICY.enforce(assessment, () -> {});
        }
        return new Assessment(assessment.violates(), Map.of(
                "inputMassKg", input,
                "outputMassKg", output,
                "actualLossRatio", loss,
                "allowedLossRatio", rule.allowedLossRatio(),
                "mode", rule.enforcementMode()));
    }

    @Override
    public void afterEvent(UUID eventId, RecordEventCommand command, Assessment assessment) {
        if (assessment.massViolation()) {
            FLAGGING_POLICY.enforce(
                    new MassBalanceAssessment(
                            decimal(assessment.details(), "inputMassKg"),
                            decimal(assessment.details(), "outputMassKg"),
                            decimal(assessment.details(), "actualLossRatio"),
                            decimal(assessment.details(), "allowedLossRatio")),
                    () -> repository.addFinding(
                            command.brandId(),
                            firstOutput(command),
                            eventId,
                            "EXCESS_PROCESS_LOSS",
                            "HIGH",
                            assessment.details()));
        }
        ProcessRule rule = resolveRule(command);
        propagateClaims(command, rule);
        rollUpImpacts(eventId, command, rule);
        detectOrphans(eventId, command);
        detectRequestedOverclaim(eventId, command);
    }

    private void propagateClaims(RecordEventCommand command, ProcessRule rule) {
        List<UUID> inputs = ids(command.links(), "INPUT");
        List<LotLink> outputs = command.links().stream().filter(link -> link.role().equals("OUTPUT")).toList();
        if (inputs.isEmpty() || outputs.isEmpty()) {
            return;
        }
        List<AllocationStrategy.AllocationTarget> targets = outputs.stream()
                .map(link -> new AllocationStrategy.AllocationTarget(link.lotId(), link.massKg(), link.pieceCount()))
                .toList();
        AllocationStrategy strategy = strategy(rule.allocationMethod(), targets);
        BigDecimal inputMass = mass(command.links(), "INPUT");
        BigDecimal outputMass = mass(command.links(), "OUTPUT");
        // Process loss cannot concentrate certified material above the input fraction; gain cannot fabricate claims.
        BigDecimal conservationRatio = inputMass.signum() > 0 && outputMass.compareTo(inputMass) < 0
                ? outputMass.divide(inputMass, 12, RoundingMode.HALF_UP)
                : BigDecimal.ONE;
        Map<String, ClaimLedgerRow> grouped = new HashMap<>();
        for (ClaimLedgerRow row : repository.claims(inputs)) {
            String key = row.claimType() + "|" + row.provenanceLotId() + "|" + row.certificateId();
            grouped.merge(
                    key,
                    row,
                    (left, right) -> new ClaimLedgerRow(
                            left.lotId(),
                            left.claimType(),
                            left.provenanceLotId(),
                            left.certificateId(),
                            left.quantity().add(right.quantity()),
                            left.unitCode(),
                            left.validUntil().isBefore(right.validUntil()) ? left.validUntil() : right.validUntil(),
                            Math.max(left.version(), right.version()),
                            left.eligible() && right.eligible()));
        }
        grouped.values().forEach(claim -> {
            BigDecimal survivingQuantity = claim.quantity()
                    .multiply(conservationRatio)
                    .setScale(9, RoundingMode.HALF_UP);
            strategy.allocate(survivingQuantity, targets, 9)
                    .forEach((lotId, amount) -> repository.insertClaim(new ClaimLedgerRow(
                            lotId,
                            claim.claimType(),
                            claim.provenanceLotId(),
                            claim.certificateId(),
                            amount,
                            claim.unitCode(),
                            claim.validUntil(),
                            claim.version() + 1,
                            claim.eligible() && !claim.validUntil().isBefore(LocalDate.now()))));
        });
    }

    private void rollUpImpacts(UUID eventId, RecordEventCommand command, ProcessRule rule) {
        List<UUID> inputs = ids(command.links(), "INPUT");
        List<LotLink> outputs = command.links().stream().filter(link -> link.role().equals("OUTPUT")).toList();
        if (outputs.isEmpty()) {
            return;
        }
        List<AllocationStrategy.AllocationTarget> targets = outputs.stream()
                .map(link -> new AllocationStrategy.AllocationTarget(link.lotId(), link.massKg(), link.pieceCount()))
                .toList();
        AllocationStrategy strategy = strategy(rule.allocationMethod(), targets);
        Map<String, ImpactRow> inherited = new HashMap<>();
        repository.impacts(inputs).forEach(row -> inherited.merge(
                row.impactType() + "|" + row.provenanceEventId(),
                row,
                (left, right) -> new ImpactRow(
                        left.lotId(),
                        left.impactType(),
                        left.provenanceEventId(),
                        left.amount().add(right.amount()),
                        left.unitCode(),
                        Math.max(left.version(), right.version()))));
        inherited.values().forEach(impact -> strategy.allocate(impact.amount(), targets, 9)
                .forEach((lotId, amount) -> repository.insertImpact(new ImpactRow(
                        lotId,
                        impact.impactType(),
                        impact.provenanceEventId(),
                        amount,
                        impact.unitCode(),
                        impact.version() + 1))));
        Map<String, ImpactRow> processImpacts = new HashMap<>();
        for (EmissionFactor factor : repository.factors(command.processStepCode(), command.occurredAt())) {
            BigDecimal basis = factor.denominatorUnit().equals("pieces")
                    ? outputs.stream()
                            .map(link -> BigDecimal.valueOf(link.pieceCount() == null ? 0 : link.pieceCount()))
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                    : outputs.stream()
                            .map(link -> link.massKg() == null ? BigDecimal.ZERO : link.massKg())
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal amount = factor.value().multiply(basis);
            repository.insertProcessImpact(
                    eventId,
                    factor,
                    amount,
                    Map.of("basis", basis, "denominatorUnit", factor.denominatorUnit()));
            ImpactRow processImpact = new ImpactRow(
                    outputs.getFirst().lotId(),
                    factor.impactType(),
                    eventId,
                    amount,
                    factor.numeratorUnit(),
                    1);
            processImpacts.merge(
                    factor.impactType(),
                    processImpact,
                    (left, right) -> new ImpactRow(
                            left.lotId(),
                            left.impactType(),
                            left.provenanceEventId(),
                            left.amount().add(right.amount()),
                            left.unitCode(),
                            1));
        }
        processImpacts.values().forEach(impact -> strategy.allocate(impact.amount(), targets, 9)
                .forEach((lotId, amount) -> repository.insertImpact(new ImpactRow(
                        lotId,
                        impact.impactType(),
                        impact.provenanceEventId(),
                        amount,
                        impact.unitCode(),
                        1))));
    }

    private void detectOrphans(UUID eventId, RecordEventCommand command) {
        if (command.eventTypeCode().equals("RECEIVE")) {
            return;
        }
        for (UUID output : ids(command.links(), "OUTPUT")) {
            boolean hasParent = command.edges().stream().anyMatch(edge -> edge.childLotId().equals(output));
            if (!hasParent || !repository.reachesRegisteredSource(command.brandId(), output)) {
                repository.addFinding(
                        command.brandId(), output, eventId, "ORPHAN_LOT", "HIGH", Map.of("eligible", false));
            }
        }
    }

    private void detectRequestedOverclaim(UUID eventId, RecordEventCommand command) {
        Object type = command.payload().get("claimType");
        Object percentValue = command.payload().get("claimedPercent");
        UUID output = firstOutput(command);
        if (type == null || percentValue == null || output == null) {
            return;
        }
        BigDecimal percent = new BigDecimal(percentValue.toString());
        LotLink outputLink = command.links().stream()
                .filter(link -> link.role().equals("OUTPUT") && link.lotId().equals(output))
                .findFirst()
                .orElseThrow();
        BigDecimal certified = repository.claims(List.of(output)).stream()
                .filter(row -> row.claimType().equals(type.toString()) && row.eligible())
                .map(ClaimLedgerRow::quantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal requested = outputLink.massKg().multiply(percent).divide(BigDecimal.valueOf(100), 9, RoundingMode.HALF_UP);
        if (requested.compareTo(certified) > 0) {
            repository.addFinding(
                    command.brandId(),
                    output,
                    eventId,
                    "OVERCLAIMED_CONTENT",
                    "HIGH",
                    Map.of("requestedKg", requested, "certifiedCapKg", certified));
        }
    }

    private ProcessRule resolveRule(RecordEventCommand command) {
        return repository.activeRule(command.processStepCode(), command.occurredAt())
                .orElse(new ProcessRule(command.processStepCode(), BigDecimal.ONE, "FLAG", "MASS"));
    }

    private AllocationStrategy strategy(
            String method, List<AllocationStrategy.AllocationTarget> targets) {
        boolean hasPieceBasis = targets.stream()
                .map(AllocationStrategy.AllocationTarget::pieceCount)
                .filter(java.util.Objects::nonNull)
                .anyMatch(count -> count > 0);
        return method.equals("PIECE_COUNT") && hasPieceBasis
                ? PIECE_STRATEGY
                : MASS_STRATEGY;
    }

    private BigDecimal mass(List<LotLink> links, String role) {
        return links.stream()
                .filter(link -> link.role().equals(role))
                .map(link -> link.massKg() == null ? BigDecimal.ZERO : link.massKg())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<UUID> ids(List<LotLink> links, String role) {
        return links.stream().filter(link -> link.role().equals(role)).map(LotLink::lotId).toList();
    }

    private UUID firstOutput(RecordEventCommand command) {
        return command.links().stream()
                .filter(link -> link.role().equals("OUTPUT"))
                .map(LotLink::lotId)
                .findFirst()
                .orElse(null);
    }

    private BigDecimal decimal(Map<String, Object> details, String key) {
        return new BigDecimal(details.get(key).toString());
    }
}
