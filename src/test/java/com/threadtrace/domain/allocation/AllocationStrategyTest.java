package com.threadtrace.domain.allocation;

import static org.assertj.core.api.Assertions.assertThat;

import com.threadtrace.domain.allocation.AllocationStrategy.AllocationTarget;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AllocationStrategyTest {
    private final UUID first = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final UUID second = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    void massAllocationConservesDiamondQuantityDespiteRounding() {
        var result = new MassAllocationStrategy().allocate(
                new BigDecimal("100"),
                List.of(
                        new AllocationTarget(first, new BigDecimal("33.333"), 1),
                        new AllocationTarget(second, new BigDecimal("66.667"), 1)),
                3);

        assertThat(result.values()).containsExactlyInAnyOrder(new BigDecimal("33.333"), new BigDecimal("66.667"));
        assertThat(result.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("100");
    }

    @Test
    void pieceAllocationUsesPiecesRatherThanMass() {
        var result = new PieceCountAllocationStrategy().allocate(
                new BigDecimal("12"),
                List.of(
                        new AllocationTarget(first, new BigDecimal("90"), 1),
                        new AllocationTarget(second, new BigDecimal("10"), 3)),
                3);

        assertThat(result.get(first)).isEqualByComparingTo("3");
        assertThat(result.get(second)).isEqualByComparingTo("9");
    }
}
