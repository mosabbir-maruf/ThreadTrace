package com.threadtrace.web.auditor.dto;

import com.threadtrace.application.passport.PassportModels.AuditorPassportSnapshot;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record AuditorPassportDto(
        String passportCode,
        int version,
        UUID brandId,
        Instant generatedAt,
        List<ConfidentialSupplierDto> suppliers,
        List<String> openFindings,
        Map<String, Object> brandSnapshot,
        Map<String, Object> extensions) {
    public record ConfidentialSupplierDto(
            UUID partyId,
            String legalName,
            String exactAddress,
            Integer workerCount,
            BigDecimal unitPrice,
            String currency) {}

    public static AuditorPassportDto from(
            AuditorPassportSnapshot snapshot, tools.jackson.databind.ObjectMapper mapper) {
        return new AuditorPassportDto(
                snapshot.brandView().publicView().passportCode(),
                snapshot.brandView().publicView().version(),
                snapshot.brandView().brandId(),
                snapshot.brandView().publicView().generatedAt(),
                snapshot.suppliers().stream()
                        .map(supplier -> new ConfidentialSupplierDto(
                                supplier.partyId(),
                                supplier.legalName(),
                                supplier.exactAddress(),
                                supplier.workerCount(),
                                supplier.unitPrice(),
                                supplier.currency()))
                        .toList(),
                snapshot.openFindings(),
                mapper.convertValue(snapshot.brandView(), Map.class),
                snapshot.extensions());
    }
}
