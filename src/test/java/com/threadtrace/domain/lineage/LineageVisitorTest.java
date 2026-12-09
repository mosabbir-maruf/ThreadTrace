package com.threadtrace.domain.lineage;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LineageVisitorTest {
    @Test
    void diamondTraversalVisitsConvergedLotOnce() {
        LotNode root = lot(1);
        LotNode left = lot(2);
        LotNode right = lot(3);
        LotNode merged = lot(4);
        connect(1, root, left);
        connect(2, root, right);
        connect(3, left, merged);
        connect(4, right, merged);

        FootprintRollupVisitor visitor = new FootprintRollupVisitor(Map.of(
                root.lotId(), BigDecimal.ONE,
                left.lotId(), BigDecimal.ONE,
                right.lotId(), BigDecimal.ONE,
                merged.lotId(), BigDecimal.TEN));
        root.accept(visitor, new TraversalContext());

        assertThat(visitor.total()).isEqualByComparingTo("13");
    }

    private LotNode lot(long value) {
        return new LotNode(new UUID(0, value), "LOT-" + value);
    }

    private void connect(long edgeId, LotNode parent, LotNode child) {
        parent.connect(new LineageEdgeNode(
                edgeId, new UUID(1, edgeId), parent, child, BigDecimal.ONE));
    }
}
