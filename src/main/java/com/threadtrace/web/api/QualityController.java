package com.threadtrace.web.api;

import com.threadtrace.application.phase3.PhaseThreeModels.ExpiryAlert;
import com.threadtrace.application.phase3.PhaseThreeModels.QualityFinding;
import com.threadtrace.application.phase3.QualityQueryService;
import com.threadtrace.application.security.BrandScopeResolver;
import com.threadtrace.application.shared.PageResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1")
@Tag(name = "Quality Findings and Expiry Alerts")
public class QualityController {
    private final QualityQueryService quality;
    private final BrandScopeResolver scopes;

    public QualityController(QualityQueryService quality, BrandScopeResolver scopes) {
        this.quality = quality;
        this.scopes = scopes;
    }

    @GetMapping("/findings")
    @Operation(summary = "List quality and compliance findings")
    PageResult<QualityFinding> findings(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "OVERCLAIMED_CONTENT") @RequestParam(required = false) String type,
            @Parameter(example = "HIGH") @RequestParam(required = false) String severity,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "50") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return quality.findings(scopes.resolve(authentication, brandId), type, severity, page, size);
    }

    @GetMapping("/expiry-alerts")
    @Operation(summary = "List upcoming and expired certificate alerts")
    PageResult<ExpiryAlert> alerts(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "50") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return quality.alerts(scopes.resolve(authentication, brandId), page, size);
    }
}
