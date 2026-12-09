package com.threadtrace.domain.massbalance;

public interface MassBalancePolicy {
    void enforce(MassBalanceAssessment assessment, Runnable flagAction);
}
