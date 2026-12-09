package com.threadtrace.web.api;

import com.threadtrace.application.phase3.PhaseThreeModels.ExpiryAlert;
import com.threadtrace.application.phase3.PhaseThreeModels.QualityFinding;
import com.threadtrace.application.phase3.QualityQueryService;
import com.threadtrace.application.security.BrandScopeResolver;
import com.threadtrace.application.shared.PageResult;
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
public class QualityController {
    private final QualityQueryService quality;
    private final BrandScopeResolver scopes;

    public QualityController(QualityQueryService quality, BrandScopeResolver scopes) {
        this.quality = quality;
        this.scopes = scopes;
    }

    @GetMapping("/findings")
    PageResult<QualityFinding> findings(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String severity,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return quality.findings(scopes.resolve(authentication, brandId), type, severity, page, size);
    }

    @GetMapping("/expiry-alerts")
    PageResult<ExpiryAlert> alerts(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return quality.alerts(scopes.resolve(authentication, brandId), page, size);
    }
}
