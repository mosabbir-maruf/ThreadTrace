package com.threadtrace.application.imports;

import com.threadtrace.application.imports.ImportModels.ImportJobView;
import com.threadtrace.application.imports.ImportModels.ImportRejectionView;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ImportRepository {
    void createJob(ImportJobView job);

    void completeJob(
            UUID jobId,
            String status,
            int totalRows,
            int acceptedRows,
            int rejectedRows,
            Instant completedAt,
            Map<String, Object> summary);

    void insertRejections(UUID jobId, List<ImportRejectionView> rejections);

    Optional<ImportJobView> findJob(BrandScope scope, UUID jobId);

    PageResult<ImportJobView> listJobs(BrandScope scope, int page, int size);

    PageResult<ImportRejectionView> listRejections(BrandScope scope, UUID jobId, int page, int size);

    List<ImportRejectionView> allRejections(BrandScope scope, UUID jobId);

    Optional<LotView> findLotByCode(UUID brandId, String lotCode);

    Optional<UUID> resolveFacilityId(UUID brandId, String identifier);

    Optional<UUID> resolveProductionLineId(UUID brandId, UUID facilityId, String lineIdentifier);

    void upsertShipmentLot(
            UUID brandId,
            String shipmentCode,
            UUID lotId,
            BigDecimal quantity,
            String unitCode,
            BigDecimal massKg,
            Integer pieceCount,
            String destinationCountry,
            String buyerReference,
            Instant shippedAt);
}
