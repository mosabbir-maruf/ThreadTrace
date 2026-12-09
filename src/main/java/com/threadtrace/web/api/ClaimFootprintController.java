package com.threadtrace.web.api;

import com.threadtrace.application.phase3.ClaimFootprintService;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimSummary;
import com.threadtrace.application.phase3.PhaseThreeModels.FootprintSummary;
import com.threadtrace.application.security.BrandScopeResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/lots/{lotId}")
@Tag(name = "Claims and Environmental Footprint")
public class ClaimFootprintController {
    private final ClaimFootprintService summaries;
    private final BrandScopeResolver scopes;

    public ClaimFootprintController(ClaimFootprintService summaries, BrandScopeResolver scopes) {
        this.summaries = summaries;
        this.scopes = scopes;
    }

    @GetMapping("/claims")
    @Operation(summary = "Get allocated material claims for a lot")
    List<ClaimSummary> claims(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(description = "Lot UUID (default: seeded finished shipment DEMO-SHIP-01)", example = "70000000-0000-0000-0000-000000000009")
            @PathVariable UUID lotId) {
        return summaries.claims(scopes.resolve(authentication, brandId), lotId);
    }

    @GetMapping("/footprint")
    @Operation(summary = "Get total and per-piece CO2e, water, and energy footprint for a lot")
    FootprintSummary footprint(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(description = "Lot UUID (default: seeded finished shipment DEMO-SHIP-01)", example = "70000000-0000-0000-0000-000000000009")
            @PathVariable UUID lotId) {
        return summaries.footprint(scopes.resolve(authentication, brandId), lotId);
    }
}
