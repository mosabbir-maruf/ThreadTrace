package com.threadtrace.web.auditor.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.threadtrace.application.passport.PassportModels.AuditorPassportSnapshot;
import com.threadtrace.web.brand.dto.BrandPassportDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record AuditorPassportDto(
        BrandPassportDto brandPassport,
        List<ConfidentialSupplierDto> suppliers,
        List<String> openFindings,
        Map<String, Object> extensions) {
    public record ConfidentialSupplierDto(
            UUID partyId,
            String legalName,
            String exactAddress,
            Integer workerCount,
            BigDecimal unitPrice,
            String currency) {}

    public static AuditorPassportDto from(AuditorPassportSnapshot snapshot) {
        return new AuditorPassportDto(
                BrandPassportDto.from(snapshot.brandView()),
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
                snapshot.extensions());
    }
}
