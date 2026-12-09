package com.threadtrace.application.audit;

import com.threadtrace.application.audit.AuditModels.AuditRecord;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {
    private static final Logger LOGGER = LoggerFactory.getLogger(AuditService.class);
    private final AuditRepository repository;
    private final Clock clock;

    @Autowired
    public AuditService(AuditRepository repository) {
        this(repository, Clock.systemUTC());
    }

    AuditService(AuditRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public void record(
            String actorUsername,
            String actionCode,
            String targetType,
            String targetId,
            Map<String, Object> details) {
        repository.insert(new AuditRecord(
                UUID.randomUUID(),
                actorUsername == null || actorUsername.isBlank() ? "system" : actorUsername,
                actionCode,
                targetType,
                targetId,
                details == null ? Map.of() : Map.copyOf(details),
                clock.instant()));
        LOGGER.info(
                "Audit event action={} targetType={} targetId={} actor={}",
                actionCode,
                targetType,
                targetId,
                actorUsername);
    }
}
