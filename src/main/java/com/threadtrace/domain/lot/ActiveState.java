package com.threadtrace.domain.lot;

public final class ActiveState implements LotState {
    public static final ActiveState INSTANCE = new ActiveState();

    private ActiveState() {}

    @Override
    public String code() {
        return "ACTIVE";
    }

    @Override
    public LotState transition(LotAction action) {
        return switch (action) {
            case CUT, SEW, WASH_DYE, FINISH, CORRECT -> this;
            case PACK -> PackedState.INSTANCE;
            case SHIP -> ShippedState.INSTANCE;
            case QUARANTINE -> QuarantinedState.INSTANCE;
            case CLOSE -> ClosedState.INSTANCE;
            default -> throw new InvalidLotTransitionException(code(), action);
        };
    }
}
