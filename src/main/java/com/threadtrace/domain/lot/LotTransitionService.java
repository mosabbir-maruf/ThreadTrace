package com.threadtrace.domain.lot;

import java.util.Map;

public final class LotTransitionService {
    private static final Map<String, LotState> STATES = Map.of(
            "CREATED", CreatedState.INSTANCE,
            "ACTIVE", ActiveState.INSTANCE,
            "QUARANTINED", QuarantinedState.INSTANCE,
            "PACKED", PackedState.INSTANCE,
            "SHIPPED", ShippedState.INSTANCE,
            "CLOSED", ClosedState.INSTANCE);

    public LotState transition(String currentState, LotAction action) {
        LotState state = STATES.get(currentState);
        if (state == null) {
            throw new IllegalArgumentException("Unknown lot state: " + currentState);
        }
        return state.transition(action);
    }
}
