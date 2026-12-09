package com.threadtrace.domain.lineage;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public final class HashChainIntegrityVisitor implements LineageVisitor {
    private final Predicate<UUID> eventIntegrity;
    private final Set<UUID> invalidEvents = new LinkedHashSet<>();

    public HashChainIntegrityVisitor(Predicate<UUID> eventIntegrity) {
        this.eventIntegrity = eventIntegrity;
    }

    @Override
    public void visitEdge(LineageEdgeNode edge) {
        if (!eventIntegrity.test(edge.eventId())) {
            invalidEvents.add(edge.eventId());
        }
    }

    public boolean valid() {
        return invalidEvents.isEmpty();
    }

    public Set<UUID> invalidEvents() {
        return Set.copyOf(invalidEvents);
    }
}
