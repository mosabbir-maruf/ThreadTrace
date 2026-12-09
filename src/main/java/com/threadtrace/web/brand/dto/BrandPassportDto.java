package com.threadtrace.web.brand.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.threadtrace.application.passport.PassportModels.BrandPassportSnapshot;
import com.threadtrace.web.publicsite.dto.PublicPassportDto;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record BrandPassportDto(
        UUID brandId,
        List<String> internalSupplierIds,
        PublicPassportDto publicPassport,
        Map<String, Object> extensions) {
    public static BrandPassportDto from(BrandPassportSnapshot snapshot) {
        return new BrandPassportDto(
                snapshot.brandId(),
                snapshot.internalSupplierIds(),
                PublicPassportDto.from(snapshot.publicView()),
                snapshot.extensions());
    }
}
