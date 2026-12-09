package com.threadtrace.domain.allocation;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PieceCountAllocationStrategy implements AllocationStrategy {
    @Override
    public Map<UUID, BigDecimal> allocate(BigDecimal total, List<AllocationTarget> outputs, int scale) {
        return ProportionalAllocation.allocate(
                total,
                outputs,
                scale,
                target -> BigDecimal.valueOf(target.pieceCount() == null ? 0 : target.pieceCount()));
    }
}
