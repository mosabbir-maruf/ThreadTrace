package com.threadtrace.domain.lineage;

import java.math.BigDecimal;
import java.util.UUID;

public record LineageEdgeNode(
        long edgeId, UUID eventId, LotNode parent, LotNode child, BigDecimal allocationRatio) {}
