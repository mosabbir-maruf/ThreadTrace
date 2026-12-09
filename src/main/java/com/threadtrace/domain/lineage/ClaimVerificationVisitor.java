package com.threadtrace.domain.lineage;

import java.math.BigDecimal;
import java.util.Map;

public final class ClaimVerificationVisitor implements LineageVisitor {
    private final Map<java.util.UUID, BigDecimal> eligibleClaims;
    private BigDecimal total = BigDecimal.ZERO;

    public ClaimVerificationVisitor(Map<java.util.UUID, BigDecimal> eligibleClaims) {
        this.eligibleClaims = Map.copyOf(eligibleClaims);
    }

    @Override
    public void beginLot(LotNode lot) {
        total = total.add(eligibleClaims.getOrDefault(lot.lotId(), BigDecimal.ZERO));
    }

    public BigDecimal total() {
        return total;
    }
}
