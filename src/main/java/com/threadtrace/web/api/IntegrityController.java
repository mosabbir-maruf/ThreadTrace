package com.threadtrace.web.api;

import com.threadtrace.application.integrity.IntegrityVerificationService;
import com.threadtrace.application.lot.LotModels.IntegrityReport;
import com.threadtrace.application.security.BrandScopeResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/integrity")
@Tag(name = "Integrity")
public class IntegrityController {
    private final IntegrityVerificationService service;
    private final BrandScopeResolver scopes;

    public IntegrityController(IntegrityVerificationService service, BrandScopeResolver scopes) {
        this.service = service;
        this.scopes = scopes;
    }

    @GetMapping("/lots/{lotId}")
    @Operation(summary = "Verify a lot and every upstream per-lot hash chain")
    IntegrityReport verify(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(description = "Lot UUID (default: seeded finished shipment DEMO-SHIP-01)", example = "70000000-0000-0000-0000-000000000009")
            @PathVariable UUID lotId) {
        return service.verify(scopes.resolve(authentication, brandId), lotId);
    }
}
