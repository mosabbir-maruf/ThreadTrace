package com.threadtrace.web.api;

import com.threadtrace.application.phase3.LineageQueryService;
import com.threadtrace.application.phase3.PhaseThreeModels.TraceResult;
import com.threadtrace.application.security.BrandScopeResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Lineage Traceability")
public class TraceController {
    private final LineageQueryService lineage;
    private final BrandScopeResolver scopes;

    public TraceController(LineageQueryService lineage, BrandScopeResolver scopes) {
        this.lineage = lineage;
        this.scopes = scopes;
    }

    @GetMapping
    @Operation(summary = "Traverse lot DAG lineage backward or forward")
    TraceResult trace(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(description = "Lot UUID (default: seeded finished shipment DEMO-SHIP-01)", example = "70000000-0000-0000-0000-000000000009")
            @PathVariable UUID lotId,
            @Parameter(example = "backward") @RequestParam(defaultValue = "backward") @Pattern(regexp = "backward|forward") String direction,
            @Parameter(example = "6") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int maxDepth) {
        return lineage.trace(scopes.resolve(authentication, brandId), lotId, direction, maxDepth);
    }
}
