package com.threadtrace.application.audit;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class AuditModels {
    private AuditModels() {}

    public record AuditRecord(
            UUID id,
            String actorUsername,
            String actionCode,
            String targetType,
            String targetId,
            Map<String, Object> details,
            Instant occurredAt) {}
}
