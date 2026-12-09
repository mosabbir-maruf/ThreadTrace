package com.threadtrace.domain.allocation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

final class ProportionalAllocation {
    private ProportionalAllocation() {}

    static Map<UUID, BigDecimal> allocate(
            BigDecimal total,
            List<AllocationStrategy.AllocationTarget> targets,
            int scale,
            Function<AllocationStrategy.AllocationTarget, BigDecimal> basis) {
        if (targets.isEmpty()) {
            return Map.of();
        }
        BigDecimal denominator = targets.stream().map(basis).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (denominator.signum() <= 0) {
            throw new IllegalArgumentException("Allocation basis must be positive");
        }
        List<AllocationStrategy.AllocationTarget> ordered = targets.stream()
                .sorted((left, right) -> {
                    int byBasis = basis.apply(right).compareTo(basis.apply(left));
                    return byBasis != 0 ? byBasis : left.lotId().compareTo(right.lotId());
                })
                .toList();
        LinkedHashMap<UUID, BigDecimal> result = new LinkedHashMap<>();
        BigDecimal allocated = BigDecimal.ZERO;
        for (int index = 0; index < ordered.size(); index++) {
            var target = ordered.get(index);
            BigDecimal share = index == ordered.size() - 1
                    ? total.subtract(allocated)
                    : total.multiply(basis.apply(target)).divide(denominator, scale, RoundingMode.DOWN);
            result.put(target.lotId(), share);
            allocated = allocated.add(share);
        }
        return Map.copyOf(result);
    }
}
