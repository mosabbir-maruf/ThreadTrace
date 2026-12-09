package com.threadtrace.application.security;

import java.util.Optional;
import java.util.UUID;

public record BrandScope(Optional<UUID> brandId, boolean auditor) {
    public static BrandScope brand(UUID brandId) {
        return new BrandScope(Optional.of(brandId), false);
    }

    public static BrandScope allBrandsAuditor() {
        return new BrandScope(Optional.empty(), true);
    }

    public boolean permits(UUID candidate) {
        return auditor || brandId.filter(candidate::equals).isPresent();
    }
}
