package com.threadtrace.domain.lot;

public final class InvalidLotTransitionException extends RuntimeException {
    public InvalidLotTransitionException(String state, LotAction action) {
        super("Lot in state " + state + " cannot perform " + action);
    }
}
