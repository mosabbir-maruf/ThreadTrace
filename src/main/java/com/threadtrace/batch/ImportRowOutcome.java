package com.threadtrace.batch;

import com.threadtrace.application.imports.ImportModels.FieldRejection;
import com.threadtrace.application.imports.ImportModels.UnifiedImportRow;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public sealed interface ImportRowOutcome permits ImportRowOutcome.Accepted, ImportRowOutcome.Rejected {

    record ShipmentAttachment(
            String shipmentCode,
            BigDecimal quantity,
            String unitCode,
            BigDecimal massKg,
            Integer pieceCount,
            String destinationCountry,
            String buyerReference,
            Instant shippedAt) {}

    record Accepted(
            UnifiedImportRow row,
            RecordEventCommand command,
            UUID outputLotId,
            ShipmentAttachment shipment)
            implements ImportRowOutcome {}

    record Rejected(UnifiedImportRow row, List<FieldRejection> errors) implements ImportRowOutcome {}
}
