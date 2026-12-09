package com.threadtrace.domain.massbalance;

public final class BlockingPolicy implements MassBalancePolicy {
    @Override
    public void enforce(MassBalanceAssessment assessment, Runnable flagAction) {
        if (assessment.violates()) {
            throw new MassBalanceViolationException(assessment);
        }
    }
}
