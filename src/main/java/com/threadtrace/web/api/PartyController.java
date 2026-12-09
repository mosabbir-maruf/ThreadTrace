package com.threadtrace.web.api;

import com.threadtrace.application.party.PartyApplicationService;
import com.threadtrace.application.party.PartyModels.CreateFacility;
import com.threadtrace.application.party.PartyModels.CreateParty;
import com.threadtrace.application.party.PartyModels.CreateProductionLine;
import com.threadtrace.application.party.PartyModels.FacilityView;
import com.threadtrace.application.party.PartyModels.PartyView;
import com.threadtrace.application.party.PartyModels.ProductionLineView;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.security.BrandScopeResolver;
import com.threadtrace.application.shared.PageResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1")
@Tag(name = "Parties and facilities")
public class PartyController {
    private final PartyApplicationService service;
    private final BrandScopeResolver scopes;

    public PartyController(PartyApplicationService service, BrandScopeResolver scopes) {
        this.service = service;
        this.scopes = scopes;
    }

    @PostMapping("/parties")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a supply-chain party")
    PartyView createParty(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Valid @RequestBody PartyRequest request) {
        BrandScope scope = scopes.resolve(authentication, brandId);
        return service.createParty(
                scope,
                new CreateParty(
                        request.partyTypeCode(),
                        request.legalName(),
                        request.publicDisplayName(),
                        request.countryCode(),
                        request.externalIdentifier()));
    }

    @GetMapping("/parties")
    PageResult<PartyView> listParties(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.listParties(scopes.resolve(authentication, brandId), page, size);
    }

    @PostMapping("/facilities")
    @ResponseStatus(HttpStatus.CREATED)
    FacilityView createFacility(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Valid @RequestBody FacilityRequest request) {
        return service.createFacility(
                scopes.resolve(authentication, brandId),
                new CreateFacility(
                        request.partyId(),
                        request.name(),
                        request.countryCode(),
                        request.region(),
                        request.city(),
                        request.exactAddress(),
                        request.workerCount()));
    }

    @GetMapping("/facilities")
    PageResult<FacilityView> listFacilities(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.listFacilities(scopes.resolve(authentication, brandId), page, size);
    }

    @PostMapping("/production-lines")
    @ResponseStatus(HttpStatus.CREATED)
    ProductionLineView createLine(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Valid @RequestBody ProductionLineRequest request) {
        return service.createProductionLine(
                scopes.resolve(authentication, brandId),
                new CreateProductionLine(request.facilityId(), request.identifier(), request.name()));
    }

    @GetMapping("/production-lines")
    PageResult<ProductionLineView> listLines(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.listProductionLines(scopes.resolve(authentication, brandId), page, size);
    }

    record PartyRequest(
            @NotBlank String partyTypeCode,
            @NotBlank String legalName,
            @NotBlank String publicDisplayName,
            @Pattern(regexp = "[A-Z]{2}") String countryCode,
            String externalIdentifier) {}

    record FacilityRequest(
            @NotNull UUID partyId,
            @NotBlank String name,
            @Pattern(regexp = "[A-Z]{2}") String countryCode,
            String region,
            String city,
            String exactAddress,
            @Min(0) Integer workerCount) {}

    record ProductionLineRequest(@NotNull UUID facilityId, @NotBlank String identifier, String name) {}
}
