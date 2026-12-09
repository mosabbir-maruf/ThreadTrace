package com.threadtrace.adapters.persistence;

import com.threadtrace.application.audit.AuditModels.AuditRecord;
import com.threadtrace.application.audit.AuditRepository;
import java.sql.Timestamp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JdbcAuditRepository implements AuditRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public JdbcAuditRepository(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override
    public void insert(AuditRecord record) {
        jdbc.update(
                """
                insert into app.audit_records
                    (id, actor_username, action_code, target_type, target_id, details, occurred_at)
                values (?, ?, ?, ?, ?, ?::jsonb, ?)
                """,
                record.id(),
                record.actorUsername(),
                record.actionCode(),
                record.targetType(),
                record.targetId(),
                json(record.details()),
                Timestamp.from(record.occurredAt()));
    }

    private String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Unable to serialize audit details", exception);
        }
    }
}
