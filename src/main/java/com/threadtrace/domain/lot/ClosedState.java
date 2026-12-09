package com.threadtrace.domain.lot;

public final class ClosedState implements LotState {
    public static final ClosedState INSTANCE = new ClosedState();

    private ClosedState() {}

    @Override
    public String code() {
        return "CLOSED";
    }

    @Override
    public LotState transition(LotAction action) {
        throw new InvalidLotTransitionException(code(), action);
    }
}
