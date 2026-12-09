package com.threadtrace.domain.lot;

public final class PackedState implements LotState {
    public static final PackedState INSTANCE = new PackedState();

    private PackedState() {}

    @Override
    public String code() {
        return "PACKED";
    }

    @Override
    public LotState transition(LotAction action) {
        return switch (action) {
            case CORRECT -> this;
            case SHIP -> ShippedState.INSTANCE;
            case QUARANTINE -> QuarantinedState.INSTANCE;
            case CLOSE -> ClosedState.INSTANCE;
            default -> throw new InvalidLotTransitionException(code(), action);
        };
    }
}
