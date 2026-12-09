package com.threadtrace.application.security;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.lot.TraceabilityRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
public class BrandScopeResolver {
    private final TraceabilityRepository repository;

    public BrandScopeResolver(TraceabilityRepository repository) {
        this.repository = repository;
    }

    public BrandScope resolve(Authentication authentication, UUID requestedBrandId) {
        boolean auditor = isAuditor(authentication);
        if (auditor) {
            return BrandScope.allBrandsAuditor();
        }
        if (requestedBrandId == null
                || !repository.brandHasAccess(authentication.getName(), requestedBrandId)) {
            throw new ResourceNotFoundException("Brand-scoped resource was not found");
        }
        return BrandScope.brand(requestedBrandId);
    }

    public BrandScope resolvePortal(Authentication authentication, UUID requestedBrandId) {
        if (isAuditor(authentication)) {
            return BrandScope.allBrandsAuditor();
        }
        if (requestedBrandId != null) {
            return resolve(authentication, requestedBrandId);
        }
        List<UUID> memberships = repository.brandIdsForUser(authentication.getName());
        if (memberships.isEmpty()) {
            throw new ResourceNotFoundException("Brand-scoped resource was not found");
        }
        return BrandScope.brand(memberships.getFirst());
    }

    public List<UUID> accessibleBrands(Authentication authentication) {
        if (isAuditor(authentication)) {
            return List.of();
        }
        return repository.brandIdsForUser(authentication.getName());
    }

    public static UUID actorId(Authentication authentication) {
        return UUID.nameUUIDFromBytes(authentication.getName().getBytes(StandardCharsets.UTF_8));
    }

    public static void requireAuditor(Authentication authentication) {
        if (!hasAuditorRole(authentication)) {
            throw new AccessDeniedException("Auditor role is required");
        }
    }

    private boolean isAuditor(Authentication authentication) {
        return hasAuditorRole(authentication);
    }

    private static boolean hasAuditorRole(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_AUDITOR"));
    }
}
