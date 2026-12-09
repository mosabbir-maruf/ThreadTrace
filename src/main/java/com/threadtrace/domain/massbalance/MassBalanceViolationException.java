package com.threadtrace.domain.massbalance;

public final class MassBalanceViolationException extends RuntimeException {
    public MassBalanceViolationException(MassBalanceAssessment assessment) {
        super("Process loss " + assessment.actualLossRatio() + " exceeds allowed "
                + assessment.allowedLossRatio());
    }
}
