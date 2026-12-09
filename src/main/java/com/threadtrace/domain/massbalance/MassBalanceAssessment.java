package com.threadtrace.domain.massbalance;

import java.math.BigDecimal;

public record MassBalanceAssessment(
        BigDecimal inputMassKg,
        BigDecimal outputMassKg,
        BigDecimal actualLossRatio,
        BigDecimal allowedLossRatio) {
    public boolean violates() {
        return outputMassKg.compareTo(inputMassKg) > 0
                || actualLossRatio.compareTo(allowedLossRatio) > 0;
    }
}
