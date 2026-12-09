package com.threadtrace.domain.lot;

public final class ShippedState implements LotState {
    public static final ShippedState INSTANCE = new ShippedState();

    private ShippedState() {}

    @Override
    public String code() {
        return "SHIPPED";
    }

    @Override
    public LotState transition(LotAction action) {
        return switch (action) {
            case CORRECT -> this;
            case CLOSE -> ClosedState.INSTANCE;
            default -> throw new InvalidLotTransitionException(code(), action);
        };
    }
}
