package com.threadtrace.domain.allocation;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MassAllocationStrategy implements AllocationStrategy {
    @Override
    public Map<UUID, BigDecimal> allocate(BigDecimal total, List<AllocationTarget> outputs, int scale) {
        return ProportionalAllocation.allocate(
                total, outputs, scale, target -> target.massKg() == null ? BigDecimal.ZERO : target.massKg());
    }
}
