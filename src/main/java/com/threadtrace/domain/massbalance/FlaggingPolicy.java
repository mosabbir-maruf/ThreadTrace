package com.threadtrace.domain.massbalance;

public final class FlaggingPolicy implements MassBalancePolicy {
    @Override
    public void enforce(MassBalanceAssessment assessment, Runnable flagAction) {
        if (assessment.violates()) {
            flagAction.run();
        }
    }
}
