package com.threadtrace.domain.allocation;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface AllocationStrategy {
    Map<UUID, BigDecimal> allocate(BigDecimal total, List<AllocationTarget> outputs, int scale);

    record AllocationTarget(UUID lotId, BigDecimal massKg, Integer pieceCount) {}
}
