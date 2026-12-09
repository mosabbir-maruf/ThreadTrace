package com.threadtrace.application.passport;

import com.threadtrace.application.passport.PassportModels.*;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PassportRepository {
    PassportBuildSource buildSource(
            GeneratePassportCommand command, UUID actorId, Instant generatedAt);

    void save(BuiltPassport passport);

    PageResult<PassportSummary> list(BrandScope scope, int page, int size);

    PageResult<PassportVersionSummary> versions(
            BrandScope scope, String passportCode, int page, int size);

    Optional<BrandPassportSnapshot> brandSnapshot(
            BrandScope scope, String passportCode, Integer version);

    Optional<AuditorPassportSnapshot> auditorSnapshot(String passportCode, Integer version);

    Optional<PublicProjection> publicProjection(String passportCode, Integer version);

    Optional<GeneratePassportCommand> regenerationCommand(String passportCode);

    List<String> affectedByCertificate(UUID certificateId);

    List<String> affectedByLot(UUID lotId);

    record PublicProjection(
            String passportCode,
            int version,
            String snapshotJson,
            String etag,
            Instant generatedAt) {}
}
