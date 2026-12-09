package com.threadtrace.web.api;

import com.threadtrace.application.phase3.ClaimFootprintService;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimSummary;
import com.threadtrace.application.phase3.PhaseThreeModels.FootprintSummary;
import com.threadtrace.application.security.BrandScopeResolver;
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
public class ClaimFootprintController {
    private final ClaimFootprintService summaries;
    private final BrandScopeResolver scopes;

    public ClaimFootprintController(ClaimFootprintService summaries, BrandScopeResolver scopes) {
        this.summaries = summaries;
        this.scopes = scopes;
    }

    @GetMapping("/claims")
    List<ClaimSummary> claims(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @PathVariable UUID lotId) {
        return summaries.claims(scopes.resolve(authentication, brandId), lotId);
    }

    @GetMapping("/footprint")
    FootprintSummary footprint(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @PathVariable UUID lotId) {
        return summaries.footprint(scopes.resolve(authentication, brandId), lotId);
    }
}
