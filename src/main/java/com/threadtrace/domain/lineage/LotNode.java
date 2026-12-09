package com.threadtrace.domain.lineage;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class LotNode implements LineageComponent {
    private final UUID lotId;
    private final String lotCode;
    private final List<LineageEdgeNode> children = new ArrayList<>();

    public LotNode(UUID lotId, String lotCode) {
        this.lotId = lotId;
        this.lotCode = lotCode;
    }

    @Override
    public UUID lotId() {
        return lotId;
    }

    public String lotCode() {
        return lotCode;
    }

    @Override
    public List<LineageEdgeNode> children() {
        return List.copyOf(children);
    }

    public void connect(LineageEdgeNode edge) {
        children.add(edge);
    }

    @Override
    public void accept(LineageVisitor visitor, TraversalContext context) {
        if (!context.enter(lotId)) {
            return;
        }
        visitor.beginLot(this);
        for (LineageEdgeNode edge : children) {
            if (context.visitEdge(edge.edgeId())) {
                visitor.visitEdge(edge);
                edge.child().accept(visitor, context);
            }
        }
        visitor.endLot(this);
        context.leave(lotId);
    }
}
