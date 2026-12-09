package com.threadtrace.domain.lot;

public final class QuarantinedState implements LotState {
    public static final QuarantinedState INSTANCE = new QuarantinedState();

    private QuarantinedState() {}

    @Override
    public String code() {
        return "QUARANTINED";
    }

    @Override
    public LotState transition(LotAction action) {
        return switch (action) {
            case CORRECT -> this;
            case RELEASE -> ActiveState.INSTANCE;
            case CLOSE -> ClosedState.INSTANCE;
            default -> throw new InvalidLotTransitionException(code(), action);
        };
    }
}
