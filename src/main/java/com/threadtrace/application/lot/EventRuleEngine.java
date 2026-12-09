package com.threadtrace.application.lot;

import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import java.util.Map;
import java.util.UUID;

public interface EventRuleEngine {
    Assessment beforeEvent(RecordEventCommand command);

    void afterEvent(UUID eventId, RecordEventCommand command, Assessment assessment);

    record Assessment(boolean massViolation, Map<String, Object> details) {
        public static Assessment none() {
            return new Assessment(false, Map.of());
        }
    }
}
