package com.threadtrace.domain.lot;

public interface LotState {
    String code();

    LotState transition(LotAction action);
}
