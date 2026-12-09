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
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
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
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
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
    @Operation(summary = "List parties visible in caller scope")
    PageResult<PartyView> listParties(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "50") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.listParties(scopes.resolve(authentication, brandId), page, size);
    }

    @PostMapping("/facilities")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a production facility")
    FacilityView createFacility(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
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
    @Operation(summary = "List facilities visible in caller scope")
    PageResult<FacilityView> listFacilities(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "50") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.listFacilities(scopes.resolve(authentication, brandId), page, size);
    }

    @PostMapping("/production-lines")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a production line inside a facility")
    ProductionLineView createLine(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Valid @RequestBody ProductionLineRequest request) {
        return service.createProductionLine(
                scopes.resolve(authentication, brandId),
                new CreateProductionLine(request.facilityId(), request.identifier(), request.name()));
    }

    @GetMapping("/production-lines")
    @Operation(summary = "List production lines visible in caller scope")
    PageResult<ProductionLineView> listLines(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "50") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.listProductionLines(scopes.resolve(authentication, brandId), page, size);
    }

    record PartyRequest(
            @Schema(example = "SUPPLIER") @NotBlank String partyTypeCode,
            @Schema(example = "Minho Garment Mill Lda") @NotBlank String legalName,
            @Schema(example = "Minho Garment Mill") @NotBlank String publicDisplayName,
            @Schema(example = "PT") @Pattern(regexp = "[A-Z]{2}") String countryCode,
            @Schema(example = "SUP-PT-880") String externalIdentifier) {}

    record FacilityRequest(
            @Schema(example = "31111111-1111-1111-1111-111111111111") @NotNull UUID partyId,
            @Schema(example = "Porto Dye & Finishing House") @NotBlank String name,
            @Schema(example = "PT") @Pattern(regexp = "[A-Z]{2}") String countryCode,
            @Schema(example = "Norte") String region,
            @Schema(example = "Porto") String city,
            @Schema(example = "Rua Industrial 120, 4450 Porto") String exactAddress,
            @Schema(example = "240") @Min(0) Integer workerCount) {}

    record ProductionLineRequest(
            @Schema(example = "42222222-2222-2222-2222-222222222222") @NotNull UUID facilityId,
            @Schema(example = "CUT-LINE-02") @NotBlank String identifier,
            @Schema(example = "Automated Cutting Line 2") String name) {}
}
