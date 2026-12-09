package com.threadtrace.application.passport;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.passport.PassportModels.*;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class PassportApplicationService {
    private final PassportRepository repository;
    private final PassportBuilder builder;
    private final PublicPassportCacheWriter cache;
    private final Clock clock;

    @Autowired
    public PassportApplicationService(
            PassportRepository repository,
            PassportBuilder builder,
            PublicPassportCacheWriter cache) {
        this(repository, builder, cache, Clock.systemUTC());
    }

    PassportApplicationService(
            PassportRepository repository,
            PassportBuilder builder,
            PublicPassportCacheWriter cache,
            Clock clock) {
        this.repository = repository;
        this.builder = builder;
        this.cache = cache;
        this.clock = clock;
    }

    @Transactional
    public BuiltPassport generate(BrandScope scope, UUID actorId, GeneratePassportCommand command) {
        if (!scope.permits(command.brandId())) {
            throw new ResourceNotFoundException("Passport source was not found");
        }
        BuiltPassport passport =
                builder.build(repository.buildSource(command, actorId, clock.instant()));
        repository.save(passport);
        cache.publish(passport);
        return passport;
    }

    @Transactional
    public void refresh(String passportCode) {
        GeneratePassportCommand command = repository.regenerationCommand(passportCode)
                .orElseThrow(() -> new ResourceNotFoundException("Passport was not found"));
        generate(BrandScope.allBrandsAuditor(), new UUID(0, 0), command);
    }

    @Transactional(readOnly = true)
    public PageResult<PassportSummary> list(BrandScope scope, int page, int size) {
        return repository.list(scope, page, size);
    }

    @Transactional(readOnly = true)
    public PageResult<PassportVersionSummary> versions(
            BrandScope scope, String code, int page, int size) {
        return repository.versions(scope, code, page, size);
    }
}
