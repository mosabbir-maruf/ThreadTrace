package com.threadtrace.web.api;

import com.threadtrace.application.passport.AudienceProtectionProxy;
import com.threadtrace.application.passport.PassportApplicationService;
import com.threadtrace.application.passport.PassportModels.*;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.security.BrandScopeResolver;
import com.threadtrace.application.shared.PageResult;
import com.threadtrace.web.auditor.dto.AuditorPassportDto;
import com.threadtrace.web.brand.dto.BrandPassportDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@Validated
@RequestMapping("/api/v1/passports")
@Tag(name = "Versioned Digital Product Passports")
public class PassportController {
    private final PassportApplicationService passports;
    private final AudienceProtectionProxy audiences;
    private final BrandScopeResolver scopes;
    private final ObjectMapper mapper;

    public PassportController(
            PassportApplicationService passports,
            AudienceProtectionProxy audiences,
            BrandScopeResolver scopes,
            ObjectMapper mapper) {
        this.passports = passports;
        this.audiences = audiences;
        this.scopes = scopes;
        this.mapper = mapper;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Generate or republish a versioned Digital Product Passport")
    PublicPassportSnapshot generate(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID requestedBrandId,
            @Valid @RequestBody GenerateRequest request) {
        BrandScope scope = scopes.resolve(authentication, requestedBrandId);
        UUID actor = UUID.nameUUIDFromBytes(authentication.getName().getBytes(StandardCharsets.UTF_8));
        return passports.generate(
                        scope,
                        actor,
                        new GeneratePassportCommand(
                                request.brandId(),
                                request.passportCode(),
                                request.styleCode(),
                                request.shipmentId()))
                .publicSnapshot();
    }

    @GetMapping
    @Operation(summary = "List passports visible in the caller's scope")
    PageResult<PassportSummary> list(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "50") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return passports.list(scopes.resolve(authentication, brandId), page, size);
    }

    @GetMapping("/{code}")
    @Operation(summary = "Fetch audience-specific passport snapshot (Brand or Auditor)")
    Object detail(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "PP-DEMO-001") @PathVariable String code,
            @Parameter(example = "1") @RequestParam(name = "v", required = false) @Min(1) Integer version) {
        BrandScope scope = scopes.resolve(authentication, brandId);
        return scope.auditor()
                ? AuditorPassportDto.from(audiences.auditor(code, version), mapper)
                : BrandPassportDto.from(audiences.brand(scope, code, version), mapper);
    }

    @GetMapping("/{code}/versions")
    @Operation(summary = "List immutable version history for a passport")
    PageResult<PassportVersionSummary> versions(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "PP-DEMO-001") @PathVariable String code,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "50") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return passports.versions(scopes.resolve(authentication, brandId), code, page, size);
    }

    record GenerateRequest(
            @Schema(example = "11111111-1111-1111-1111-111111111111") @NotNull UUID brandId,
            @Schema(example = "PP-DEMO-001") @NotBlank String passportCode,
            @Schema(example = "OVERSHIRT-AW26") @NotBlank String styleCode,
            @Schema(example = "70000000-0000-0000-0000-000000000009") @NotNull UUID shipmentId) {}
}
