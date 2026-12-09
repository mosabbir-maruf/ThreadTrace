package com.threadtrace.domain.lot;

public final class CreatedState implements LotState {
    public static final CreatedState INSTANCE = new CreatedState();

    private CreatedState() {}

    @Override
    public String code() {
        return "CREATED";
    }

    @Override
    public LotState transition(LotAction action) {
        return switch (action) {
            case RECEIVE, CORRECT -> ActiveState.INSTANCE;
            case CUT, SEW, WASH_DYE, FINISH -> ActiveState.INSTANCE;
            case PACK -> PackedState.INSTANCE;
            case SHIP -> ShippedState.INSTANCE;
            case QUARANTINE -> QuarantinedState.INSTANCE;
            case CLOSE -> ClosedState.INSTANCE;
            default -> throw new InvalidLotTransitionException(code(), action);
        };
    }
}
