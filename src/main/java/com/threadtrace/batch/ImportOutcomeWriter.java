package com.threadtrace.batch;

import com.threadtrace.application.error.BusinessRuleViolationException;
import com.threadtrace.application.error.CycleDetectedException;
import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.imports.ImportModels.FieldRejection;
import com.threadtrace.application.imports.ImportModels.ImportRejectionView;
import com.threadtrace.application.imports.ImportModels.UnifiedImportRow;
import com.threadtrace.application.imports.ImportRepository;
import com.threadtrace.application.lot.LotEventApplicationService;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.batch.ImportRowOutcome.Accepted;
import com.threadtrace.batch.ImportRowOutcome.Rejected;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.listener.StepExecutionListener;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

public class ImportOutcomeWriter implements ItemWriter<ImportRowOutcome>, StepExecutionListener {
    private final UUID jobId;
    private final UUID brandId;
    private final UUID actorId;
    private final LotEventApplicationService lotEvents;
    private final ImportRepository importRepository;
    private final TransactionTemplate requiresNew;
    private final AtomicInteger totalRows = new AtomicInteger();
    private final AtomicInteger acceptedRows = new AtomicInteger();
    private final AtomicInteger rejectedRows = new AtomicInteger();

    public ImportOutcomeWriter(
            UUID jobId,
            UUID brandId,
            UUID actorId,
            LotEventApplicationService lotEvents,
            ImportRepository importRepository,
            PlatformTransactionManager transactionManager) {
        this.jobId = jobId;
        this.brandId = brandId;
        this.actorId = actorId;
        this.lotEvents = lotEvents;
        this.importRepository = importRepository;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void write(Chunk<? extends ImportRowOutcome> chunk) {
        for (ImportRowOutcome item : chunk) {
            totalRows.incrementAndGet();
            switch (item) {
                case Accepted accepted -> writeAccepted(accepted);
                case Rejected rejected -> writeRejected(rejected.row(), rejected.errors());
            }
        }
    }

    @Override
    public ExitStatus afterStep(StepExecution stepExecution) {
        int total = totalRows.get();
        int accepted = acceptedRows.get();
        int rejected = rejectedRows.get();
        String status = rejected == 0 ? "COMPLETED" : (accepted == 0 ? "FAILED" : "PARTIAL");
        importRepository.completeJob(
                jobId,
                status,
                total,
                accepted,
                rejected,
                Instant.now(),
                Map.of(
                        "stepExecutionId", stepExecution.getId(),
                        "totalRows", total,
                        "acceptedRows", accepted,
                        "rejectedRows", rejected));
        return ExitStatus.COMPLETED;
    }

    private void writeAccepted(Accepted accepted) {
        try {
            requiresNew.executeWithoutResult(status -> {
                lotEvents.record(BrandScope.brand(brandId), actorId, accepted.command());
                if (accepted.shipment() != null) {
                    var shipment = accepted.shipment();
                    importRepository.upsertShipmentLot(
                            brandId,
                            shipment.shipmentCode(),
                            accepted.outputLotId(),
                            shipment.quantity(),
                            shipment.unitCode(),
                            shipment.massKg(),
                            shipment.pieceCount(),
                            shipment.destinationCountry(),
                            shipment.buyerReference(),
                            shipment.shippedAt());
                }
            });
            acceptedRows.incrementAndGet();
        } catch (CycleDetectedException exception) {
            writeRejected(
                    accepted.row(),
                    List.of(new FieldRejection(
                            "source_lot_code",
                            "CYCLE_DETECTED",
                            String.join(",", accepted.row().sourceLotCodes()),
                            exception.getMessage())));
        } catch (BusinessRuleViolationException exception) {
            writeRejected(
                    accepted.row(),
                    List.of(new FieldRejection(
                            "row",
                            "BUSINESS_RULE_VIOLATION",
                            accepted.row().targetLotCode(),
                            exception.getMessage())));
        } catch (ResourceNotFoundException exception) {
            writeRejected(
                    accepted.row(),
                    List.of(new FieldRejection(
                            "source_lot_code",
                            "UNKNOWN_OR_UNAUTHORIZED_LOT",
                            String.join(",", accepted.row().sourceLotCodes()),
                            exception.getMessage())));
        } catch (DataAccessException exception) {
            writeRejected(
                    accepted.row(),
                    List.of(new FieldRejection(
                            "target_lot_code",
                            "DATA_CONFLICT",
                            accepted.row().targetLotCode(),
                            "Row conflicted with existing traceability data")));
        }
    }

    private void writeRejected(UnifiedImportRow row, List<FieldRejection> errors) {
        Map<String, Object> rawMap = new LinkedHashMap<>(row.rawRow());
        List<ImportRejectionView> views = errors.stream()
                .map(error -> new ImportRejectionView(
                        UUID.randomUUID(),
                        jobId,
                        row.rowNumber(),
                        error.fieldName(),
                        error.errorCode(),
                        error.rejectedValue(),
                        error.message(),
                        rawMap))
                .toList();
        requiresNew.executeWithoutResult(status -> importRepository.insertRejections(jobId, views));
        rejectedRows.incrementAndGet();
    }
}
