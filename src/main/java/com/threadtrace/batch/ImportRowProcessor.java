package com.threadtrace.batch;

import com.threadtrace.application.imports.ImportModels.FieldRejection;
import com.threadtrace.application.imports.ImportModels.UnifiedImportRow;
import com.threadtrace.application.imports.ImportRepository;
import com.threadtrace.application.lot.LotModels.Edge;
import com.threadtrace.application.lot.LotModels.LotDraft;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import com.threadtrace.application.phase3.PhaseThreeModels.ProcessRule;
import com.threadtrace.application.phase3.PhaseThreeRepository;
import com.threadtrace.batch.ImportRowOutcome.Accepted;
import com.threadtrace.batch.ImportRowOutcome.Rejected;
import com.threadtrace.batch.ImportRowOutcome.ShipmentAttachment;
import com.threadtrace.domain.lot.InvalidLotTransitionException;
import com.threadtrace.domain.lot.LotAction;
import com.threadtrace.domain.lot.LotTransitionService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.batch.infrastructure.item.ItemProcessor;

public class ImportRowProcessor implements ItemProcessor<UnifiedImportRow, ImportRowOutcome> {
    private static final LotTransitionService TRANSITIONS = new LotTransitionService();
    private static final ProcessRule DEFAULT_CUT_RULE =
            new ProcessRule("CUT", BigDecimal.ONE, "FLAG", "MASS");

    private final UUID jobId;
    private final UUID brandId;
    private final ImportRepository importRepository;
    private final PhaseThreeRepository phaseThreeRepository;
    private final Map<String, Optional<UUID>> facilityCache = new HashMap<>();
    private final Map<String, Optional<UUID>> lineCache = new HashMap<>();
    private final Map<Instant, ProcessRule> cutRuleCache = new HashMap<>();

    public ImportRowProcessor(
            UUID jobId,
            UUID brandId,
            ImportRepository importRepository,
            PhaseThreeRepository phaseThreeRepository) {
        this.jobId = jobId;
        this.brandId = brandId;
        this.importRepository = importRepository;
        this.phaseThreeRepository = phaseThreeRepository;
    }

    @Override
    public ImportRowOutcome process(UnifiedImportRow row) {
        List<FieldRejection> errors = new ArrayList<>(row.parseErrors());

        if (row.targetLotCode() != null && row.sourceLotCodes().contains(row.targetLotCode())) {
            errors.add(new FieldRejection(
                    "target_lot_code",
                    "CYCLE_DETECTED",
                    row.targetLotCode(),
                    "Target lot cannot also be a source lot"));
        }

        if (row.targetLotCode() != null
                && importRepository.findLotByCode(brandId, row.targetLotCode()).isPresent()) {
            errors.add(new FieldRejection(
                    "target_lot_code",
                    "DUPLICATE_LOT_CODE",
                    row.targetLotCode(),
                    "Target lot code already exists for this brand"));
        }

        LotAction action = parseAction(row.eventType());
        List<LotView> sourceLots = new ArrayList<>();
        for (String sourceCode : row.sourceLotCodes()) {
            LotView lot = importRepository.findLotByCode(brandId, sourceCode).orElse(null);
            if (lot == null) {
                errors.add(new FieldRejection(
                        "source_lot_code",
                        "UNKNOWN_OR_UNAUTHORIZED_LOT",
                        sourceCode,
                        "Source lot was not found in this brand's scope"));
                continue;
            }
            sourceLots.add(lot);
            if (action != null) {
                try {
                    TRANSITIONS.transition(lot.lifecycleStateCode(), action);
                } catch (InvalidLotTransitionException exception) {
                    errors.add(new FieldRejection(
                            "source_lot_code",
                            "INVALID_LOT_STATE",
                            lot.lifecycleStateCode(),
                            exception.getMessage()));
                }
            }
        }

        UUID facilityId = null;
        if (row.facilityIdentifier() != null) {
            facilityId = facilityCache
                    .computeIfAbsent(
                            row.facilityIdentifier(),
                            identifier -> importRepository.resolveFacilityId(brandId, identifier))
                    .orElse(null);
            if (facilityId == null) {
                errors.add(new FieldRejection(
                        "facility",
                        "UNKNOWN_FACILITY",
                        row.facilityIdentifier(),
                        "Facility was not found in this brand's authorized network"));
            }
        }

        UUID lineId = null;
        if (row.lineIdentifier() != null) {
            UUID resolvedFacilityKey = facilityId;
            String lineCacheKey = (resolvedFacilityKey == null ? "*" : resolvedFacilityKey)
                    + "|"
                    + row.lineIdentifier();
            lineId = lineCache
                    .computeIfAbsent(
                            lineCacheKey,
                            ignored -> importRepository.resolveProductionLineId(
                                    brandId, resolvedFacilityKey, row.lineIdentifier()))
                    .orElse(null);
            if (lineId == null) {
                errors.add(new FieldRejection(
                        "line_identifier",
                        "UNKNOWN_PRODUCTION_LINE",
                        row.lineIdentifier(),
                        "Production line was not found"));
            }
        }

        Instant occurredAt = row.occurredAt() != null ? row.occurredAt() : Instant.now();
        if ("CUT".equals(row.eventType())
                && row.inputQuantity() != null
                && row.inputQuantity().signum() > 0
                && row.massKg() != null) {
            ProcessRule rule = cutRuleCache.computeIfAbsent(
                    occurredAt,
                    at -> phaseThreeRepository.activeRule("CUT", at).orElse(DEFAULT_CUT_RULE));
            BigDecimal loss = BigDecimal.ONE.subtract(
                    row.massKg().divide(row.inputQuantity(), 12, RoundingMode.HALF_UP));
            if ("BLOCK".equals(rule.enforcementMode()) && loss.compareTo(rule.allowedLossRatio()) > 0) {
                errors.add(new FieldRejection(
                        "output_mass_kg",
                        "EXCESS_PROCESS_LOSS",
                        row.massKg().toPlainString(),
                        "Cutting loss ratio "
                                + loss.setScale(4, RoundingMode.HALF_UP)
                                + " exceeds allowed limit "
                                + rule.allowedLossRatio()));
            }
        }

        if (!errors.isEmpty() || sourceLots.isEmpty()) {
            return new Rejected(row, List.copyOf(errors));
        }

        LotView primarySource = sourceLots.getFirst();
        UUID outputLotId = UUID.randomUUID();
        UUID resolvedFacilityId = facilityId != null ? facilityId : primarySource.facilityId();
        LotDraft outputDraft = new LotDraft(
                outputLotId,
                row.targetLotCode(),
                row.lotKindCode(),
                primarySource.ownerPartyId(),
                resolvedFacilityId,
                row.outputQuantity(),
                row.unitCode(),
                row.massKg(),
                row.pieceCount(),
                null,
                null,
                primarySource.materialAttributes());

        List<LotLink> links = new ArrayList<>();
        List<Edge> edges = new ArrayList<>();
        if ("CUT".equals(row.eventType())) {
            links.add(new LotLink(
                    primarySource.id(),
                    "INPUT",
                    row.inputQuantity(),
                    primarySource.unitCode(),
                    row.inputQuantity(),
                    primarySource.pieceCount()));
            edges.add(new Edge(
                    primarySource.id(),
                    outputLotId,
                    row.massKg(),
                    primarySource.unitCode(),
                    row.massKg(),
                    row.pieceCount(),
                    BigDecimal.ONE));
        } else {
            BigDecimal totalInputMass = sourceLots.stream()
                    .map(lot -> lot.massKg() == null ? BigDecimal.ZERO : lot.massKg())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal evenRatio = BigDecimal.ONE.divide(
                    BigDecimal.valueOf(sourceLots.size()), 12, RoundingMode.HALF_UP);
            for (LotView sourceLot : sourceLots) {
                links.add(new LotLink(
                        sourceLot.id(),
                        "INPUT",
                        sourceLot.quantity(),
                        sourceLot.unitCode(),
                        sourceLot.massKg(),
                        sourceLot.pieceCount()));
                BigDecimal ratio = totalInputMass.signum() > 0 && sourceLot.massKg() != null && sourceLot.massKg().signum() > 0
                        ? sourceLot.massKg().divide(totalInputMass, 12, RoundingMode.HALF_UP)
                        : evenRatio;
                edges.add(new Edge(
                        sourceLot.id(),
                        outputLotId,
                        sourceLot.quantity(),
                        sourceLot.unitCode(),
                        sourceLot.massKg(),
                        sourceLot.pieceCount(),
                        ratio));
            }
        }
        links.add(new LotLink(
                outputLotId,
                "OUTPUT",
                row.outputQuantity(),
                row.unitCode(),
                row.massKg(),
                row.pieceCount()));

        RecordEventCommand command = new RecordEventCommand(
                brandId,
                row.eventType(),
                row.processStep(),
                occurredAt,
                resolvedFacilityId,
                lineId,
                null,
                List.of(outputDraft),
                List.copyOf(links),
                List.copyOf(edges),
                Map.of("importJobId", jobId.toString(), "rowNumber", row.rowNumber()));

        ShipmentAttachment shipment = row.shipmentCode() == null || row.shipmentCode().isBlank()
                ? null
                : new ShipmentAttachment(
                        row.shipmentCode(),
                        row.outputQuantity(),
                        row.unitCode(),
                        row.massKg(),
                        row.pieceCount(),
                        row.destinationCountry(),
                        row.buyerReference(),
                        "SHIP".equals(row.eventType()) ? occurredAt : null);

        return new Accepted(row, command, outputLotId, shipment);
    }

    private LotAction parseAction(String eventType) {
        if (eventType == null) {
            return null;
        }
        try {
            return LotAction.valueOf(eventType);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
