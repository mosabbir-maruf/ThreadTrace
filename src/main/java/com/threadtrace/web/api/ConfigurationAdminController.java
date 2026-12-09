package com.threadtrace.web.api;

import com.threadtrace.application.audit.AuditService;
import com.threadtrace.application.phase3.ConfigurationAdminService;
import com.threadtrace.application.phase3.PhaseThreeModels.EmissionFactor;
import com.threadtrace.application.phase3.PhaseThreeModels.ProcessRule;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/config")
@Tag(name = "Configuration Admin (Auditor Only)")
public class ConfigurationAdminController {
    private final ConfigurationAdminService configuration;
    private final AuditService audit;

    public ConfigurationAdminController(ConfigurationAdminService configuration, AuditService audit) {
        this.configuration = configuration;
        this.audit = audit;
    }

    @PostMapping("/certificate-types")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a new certificate type catalog entry")
    void certificateType(
            Authentication authentication, @Valid @RequestBody CertificateTypeRequest request) {
        requireAuditor(authentication);
        configuration.createCertificateType(request.code(), request.name(), request.claimCodes());
        audit.record(authentication.getName(), "CONFIG_CERTIFICATE_TYPE_CREATED", "CONFIG", request.code(), Map.of());
    }

    @PostMapping("/claim-types")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a new claim type catalog entry")
    void claimType(Authentication authentication, @Valid @RequestBody ClaimTypeRequest request) {
        requireAuditor(authentication);
        configuration.createClaimType(request.code(), request.name(), request.publicLabel());
        audit.record(authentication.getName(), "CONFIG_CLAIM_TYPE_CREATED", "CONFIG", request.code(), Map.of());
    }

    @PostMapping("/process-steps")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a new manufacturing process step")
    void processStep(Authentication authentication, @Valid @RequestBody ProcessStepRequest request) {
        requireAuditor(authentication);
        configuration.createProcessStep(request.code(), request.name(), request.sequence());
        audit.record(authentication.getName(), "CONFIG_PROCESS_STEP_CREATED", "CONFIG", request.code(), Map.of());
    }

    @PostMapping("/emission-factors")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a new environmental emission factor")
    UUID emissionFactor(Authentication authentication, @Valid @RequestBody FactorRequest request) {
        requireAuditor(authentication);
        UUID id = configuration.createFactor(
                new EmissionFactor(
                        null,
                        request.processStep(),
                        request.code(),
                        request.impactType(),
                        request.value(),
                        request.numeratorUnit(),
                        request.denominatorUnit(),
                        request.regionCode()),
                request.validFrom());
        audit.record(authentication.getName(), "CONFIG_EMISSION_FACTOR_CREATED", "CONFIG", id.toString(), Map.of("factorCode", request.code()));
        return id;
    }

    @PostMapping("/process-rules")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a mass-balance / loss process rule")
    UUID processRule(Authentication authentication, @Valid @RequestBody RuleRequest request) {
        requireAuditor(authentication);
        UUID id = configuration.createRule(
                new ProcessRule(
                        request.processStep(),
                        request.allowedLossRatio(),
                        request.enforcementMode(),
                        request.allocationMethod()),
                request.ruleCode(),
                request.validFrom());
        audit.record(authentication.getName(), "CONFIG_PROCESS_RULE_CREATED", "CONFIG", id.toString(), Map.of("processStep", request.processStep()));
        return id;
    }

    private void requireAuditor(Authentication authentication) {
        boolean auditor = authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_AUDITOR"));
        if (!auditor) {
            throw new AccessDeniedException("Auditor role is required");
        }
    }

    record CertificateTypeRequest(
            @Schema(example = "GOTS_DEMO") @NotBlank String code,
            @Schema(example = "Global Organic Textile Standard") @NotBlank String name,
            @Schema(example = "[\"ORGANIC_CONTENT\"]") @NotNull List<@NotBlank String> claimCodes) {}

    record ClaimTypeRequest(
            @Schema(example = "ORGANIC_CONTENT") @NotBlank String code,
            @Schema(example = "Organic Content") @NotBlank String name,
            @Schema(example = "Verified organic fibre") @NotBlank String publicLabel) {}

    record ProcessStepRequest(
            @Schema(example = "STEAM_PRESS") @NotBlank String code,
            @Schema(example = "Steam Pressing") @NotBlank String name,
            @Schema(example = "65") @Min(0) @Max(10000) int sequence) {}

    record FactorRequest(
            @Schema(example = "FINISH") @NotBlank String processStep,
            @Schema(example = "FINISH_CO2_DEMO") @NotBlank String code,
            @Schema(example = "CO2E") @Pattern(regexp = "WATER|ENERGY|CO2E") String impactType,
            @Schema(example = "0.18") @NotNull @DecimalMin("0") BigDecimal value,
            @Schema(example = "kg") @NotBlank String numeratorUnit,
            @Schema(example = "kg") @NotBlank String denominatorUnit,
            @Schema(example = "PT") String regionCode,
            @Schema(example = "2026-01-01") @NotNull LocalDate validFrom) {}

    record RuleRequest(
            @Schema(example = "CUT") @NotBlank String processStep,
            @Schema(example = "CUT_LOSS_DEMO") @NotBlank String ruleCode,
            @Schema(example = "0.12") @NotNull @DecimalMin("0") BigDecimal allowedLossRatio,
            @Schema(example = "BLOCK") @Pattern(regexp = "BLOCK|FLAG") String enforcementMode,
            @Schema(example = "MASS") @Pattern(regexp = "MASS|PIECE_COUNT") String allocationMethod,
            @Schema(example = "2026-01-01T00:00:00Z") @NotNull Instant validFrom) {}
}
