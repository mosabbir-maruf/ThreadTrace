package com.threadtrace.web.api;

import com.threadtrace.application.phase3.LineageQueryService;
import com.threadtrace.application.phase3.PhaseThreeModels.TraceResult;
import com.threadtrace.application.security.BrandScopeResolver;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/lots/{lotId}/trace")
public class TraceController {
    private final LineageQueryService lineage;
    private final BrandScopeResolver scopes;

    public TraceController(LineageQueryService lineage, BrandScopeResolver scopes) {
        this.lineage = lineage;
        this.scopes = scopes;
    }

    @GetMapping
    TraceResult trace(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @PathVariable UUID lotId,
            @RequestParam(defaultValue = "backward") @Pattern(regexp = "backward|forward") String direction,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int maxDepth) {
        return lineage.trace(scopes.resolve(authentication, brandId), lotId, direction, maxDepth);
    }
}
