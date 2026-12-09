package com.threadtrace.application.audit;

import com.threadtrace.application.audit.AuditModels.AuditRecord;

public interface AuditRepository {
    void insert(AuditRecord record);
}
