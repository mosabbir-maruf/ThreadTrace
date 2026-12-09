package com.threadtrace.web.api;

import com.threadtrace.application.audit.AuditService;
import com.threadtrace.application.phase3.ConfigurationAdminService;
import com.threadtrace.application.phase3.PhaseThreeModels.EmissionFactor;
import com.threadtrace.application.phase3.PhaseThreeModels.ProcessRule;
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
public class ConfigurationAdminController {
    private final ConfigurationAdminService configuration;
    private final AuditService audit;

    public ConfigurationAdminController(ConfigurationAdminService configuration, AuditService audit) {
        this.configuration = configuration;
        this.audit = audit;
    }

    @PostMapping("/certificate-types")
    @ResponseStatus(HttpStatus.CREATED)
    void certificateType(
            Authentication authentication, @Valid @RequestBody CertificateTypeRequest request) {
        requireAuditor(authentication);
        configuration.createCertificateType(request.code(), request.name(), request.claimCodes());
        audit.record(authentication.getName(), "CONFIG_CERTIFICATE_TYPE_CREATED", "CONFIG", request.code(), Map.of());
    }

    @PostMapping("/claim-types")
    @ResponseStatus(HttpStatus.CREATED)
    void claimType(Authentication authentication, @Valid @RequestBody ClaimTypeRequest request) {
        requireAuditor(authentication);
        configuration.createClaimType(request.code(), request.name(), request.publicLabel());
        audit.record(authentication.getName(), "CONFIG_CLAIM_TYPE_CREATED", "CONFIG", request.code(), Map.of());
    }

    @PostMapping("/process-steps")
    @ResponseStatus(HttpStatus.CREATED)
    void processStep(Authentication authentication, @Valid @RequestBody ProcessStepRequest request) {
        requireAuditor(authentication);
        configuration.createProcessStep(request.code(), request.name(), request.sequence());
        audit.record(authentication.getName(), "CONFIG_PROCESS_STEP_CREATED", "CONFIG", request.code(), Map.of());
    }

    @PostMapping("/emission-factors")
    @ResponseStatus(HttpStatus.CREATED)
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
            @NotBlank String code, @NotBlank String name, @NotNull List<@NotBlank String> claimCodes) {}

    record ClaimTypeRequest(
            @NotBlank String code, @NotBlank String name, @NotBlank String publicLabel) {}

    record ProcessStepRequest(
            @NotBlank String code, @NotBlank String name, @Min(0) @Max(10000) int sequence) {}

    record FactorRequest(
            @NotBlank String processStep,
            @NotBlank String code,
            @Pattern(regexp = "WATER|ENERGY|CO2E") String impactType,
            @NotNull @DecimalMin("0") BigDecimal value,
            @NotBlank String numeratorUnit,
            @NotBlank String denominatorUnit,
            String regionCode,
            @NotNull LocalDate validFrom) {}

    record RuleRequest(
            @NotBlank String processStep,
            @NotBlank String ruleCode,
            @NotNull @DecimalMin("0") BigDecimal allowedLossRatio,
            @Pattern(regexp = "BLOCK|FLAG") String enforcementMode,
            @Pattern(regexp = "MASS|PIECE_COUNT") String allocationMethod,
            @NotNull Instant validFrom) {}
}
