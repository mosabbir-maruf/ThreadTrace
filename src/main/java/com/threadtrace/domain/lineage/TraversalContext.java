package com.threadtrace.domain.lineage;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class TraversalContext {
    private final Set<Long> visitedEdges = new HashSet<>();
    private final Set<UUID> activePath = new HashSet<>();
    private final Set<UUID> visitedLots = new HashSet<>();

    public boolean enter(UUID lotId) {
        if (activePath.contains(lotId) || !visitedLots.add(lotId)) {
            return false;
        }
        return activePath.add(lotId);
    }

    public void leave(UUID lotId) {
        activePath.remove(lotId);
    }

    public boolean visitEdge(long edgeId) {
        return visitedEdges.add(edgeId);
    }
}
