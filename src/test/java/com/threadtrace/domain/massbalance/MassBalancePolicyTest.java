package com.threadtrace.domain.massbalance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class MassBalancePolicyTest {
    private final MassBalanceAssessment violation = new MassBalanceAssessment(
            new BigDecimal("100"), new BigDecimal("80"), new BigDecimal(".20"), new BigDecimal(".10"));

    @Test
    void blockingPolicyRejectsExcessLoss() {
        assertThatThrownBy(() -> new BlockingPolicy().enforce(violation, () -> {}))
                .isInstanceOf(MassBalanceViolationException.class);
    }

    @Test
    void flaggingPolicyRecordsWithoutBlocking() {
        AtomicBoolean flagged = new AtomicBoolean();
        new FlaggingPolicy().enforce(violation, () -> flagged.set(true));
        assertThat(flagged).isTrue();
    }
}
