package com.threadtrace.domain.lineage;

public interface LineageVisitor {
    default void beginLot(LotNode lot) {}

    default void visitEdge(LineageEdgeNode edge) {}

    default void endLot(LotNode lot) {}
}
