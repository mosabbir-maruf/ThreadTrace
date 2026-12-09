package com.threadtrace.domain.lineage;

import java.math.BigDecimal;
import java.util.Map;

public final class FootprintRollupVisitor implements LineageVisitor {
    private final Map<java.util.UUID, BigDecimal> lotImpacts;
    private BigDecimal total = BigDecimal.ZERO;

    public FootprintRollupVisitor(Map<java.util.UUID, BigDecimal> lotImpacts) {
        this.lotImpacts = Map.copyOf(lotImpacts);
    }

    @Override
    public void beginLot(LotNode lot) {
        total = total.add(lotImpacts.getOrDefault(lot.lotId(), BigDecimal.ZERO));
    }

    public BigDecimal total() {
        return total;
    }
}
