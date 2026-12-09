package com.threadtrace.application.passport;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.passport.PassportModels.AuditorPassportSnapshot;
import com.threadtrace.application.passport.PassportModels.BrandPassportSnapshot;
import com.threadtrace.application.security.BrandScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AudienceProtectionProxy {
    private final PassportRepository repository;

    public AudienceProtectionProxy(PassportRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public BrandPassportSnapshot brand(BrandScope scope, String code, Integer version) {
        if (scope.auditor()) {
            throw new IllegalArgumentException("Auditor requests require the auditor view");
        }
        return repository.brandSnapshot(scope, code, version)
                .orElseThrow(() -> new ResourceNotFoundException("Passport was not found"));
    }

    @Transactional(readOnly = true)
    public AuditorPassportSnapshot auditor(String code, Integer version) {
        return repository.auditorSnapshot(code, version)
                .orElseThrow(() -> new ResourceNotFoundException("Passport was not found"));
    }
}
