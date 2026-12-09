package com.threadtrace.application.imports;

import com.threadtrace.application.shared.PageResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ImportModels {
    private ImportModels() {}

    public enum ImportSourceType {
        CUTTING_CSV,
        PACKING_XLSX
    }

    public record FieldRejection(
            String fieldName, String errorCode, String rejectedValue, String message) {}

    public record UnifiedImportRow(
            int rowNumber,
            Map<String, String> rawRow,
            String eventType,
            String processStep,
            List<String> sourceLotCodes,
            String targetLotCode,
            String lotKindCode,
            BigDecimal inputQuantity,
            BigDecimal outputQuantity,
            BigDecimal massKg,
            Integer pieceCount,
            String unitCode,
            String facilityIdentifier,
            String lineIdentifier,
            Instant occurredAt,
            String shipmentCode,
            String destinationCountry,
            String buyerReference,
            List<FieldRejection> parseErrors) {}

    public record ImportJobView(
            UUID id,
            UUID brandId,
            String sourceTypeCode,
            String originalFilename,
            String originalDocumentKey,
            String status,
            int totalRows,
            int acceptedRows,
            int rejectedRows,
            UUID submittedBy,
            Instant submittedAt,
            Instant completedAt,
            Map<String, Object> summary) {}

    public record ImportRejectionView(
            UUID id,
            UUID importJobId,
            int rowNumber,
            String fieldName,
            String errorCode,
            String rejectedValue,
            String message,
            Map<String, Object> rawRow) {}

    public record ImportJobDetail(ImportJobView job, PageResult<ImportRejectionView> rejections) {}
}
