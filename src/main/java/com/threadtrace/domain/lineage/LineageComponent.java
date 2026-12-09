package com.threadtrace.domain.lineage;

import java.util.List;
import java.util.UUID;

public interface LineageComponent {
    UUID lotId();

    List<LineageEdgeNode> children();

    void accept(LineageVisitor visitor, TraversalContext context);
}
