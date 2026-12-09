package com.threadtrace.web.brand.dto;

import com.threadtrace.application.passport.PassportModels.BrandPassportSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record BrandPassportDto(
        String passportCode,
        int version,
        String styleCode,
        UUID shipmentId,
        Instant generatedAt,
        UUID brandId,
        List<String> internalSupplierIds,
        Map<String, Object> publicSnapshot,
        Map<String, Object> extensions) {
    public static BrandPassportDto from(
            BrandPassportSnapshot snapshot, tools.jackson.databind.ObjectMapper mapper) {
        return new BrandPassportDto(
                snapshot.publicView().passportCode(),
                snapshot.publicView().version(),
                snapshot.publicView().styleCode(),
                snapshot.publicView().shipmentId(),
                snapshot.publicView().generatedAt(),
                snapshot.brandId(),
                snapshot.internalSupplierIds(),
                mapper.convertValue(snapshot.publicView(), Map.class),
                snapshot.extensions());
    }
}
