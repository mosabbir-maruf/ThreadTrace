package com.threadtrace.web.brand;

import com.threadtrace.application.phase3.PhaseThreeModels.TracePath;
import com.threadtrace.application.portal.PortalModels.BrandTraceView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TraceSvgDagBuilder {
    private static final int NODE_WIDTH = 176;
    private static final int NODE_HEIGHT = 54;
    private static final int COL_STEP = 230;
    private static final int ROW_STEP = 84;
    private static final int PAD_X = 24;
    private static final int PAD_Y = 24;

    private TraceSvgDagBuilder() {}

    public record DagNode(
            UUID lotId,
            String lotCode,
            int column,
            int x,
            int y,
            int width,
            int height,
            boolean focus,
            String tooltip) {}

    public record DagEdge(
            String label,
            int x1,
            int y1,
            int x2,
            int y2,
            int labelX,
            int labelY,
            String tooltip) {}

    public record TracePathRow(int index, List<String> steps) {}

    public record TraceDag(
            int width,
            int height,
            List<DagNode> nodes,
            List<DagEdge> edges,
            List<TracePathRow> pathRows) {}

    public static TraceDag build(BrandTraceView view) {
        boolean forward = "forward".equalsIgnoreCase(view.trace().direction());
        Map<UUID, Integer> hopDistance = new LinkedHashMap<>();
        hopDistance.put(view.focusLot().id(), 0);
        int maxHop = 0;

        for (TracePath path : view.trace().paths()) {
            List<UUID> lots = path.lotIds();
            for (int i = 0; i < lots.size(); i++) {
                int hop = i;
                maxHop = Math.max(maxHop, hop);
                hopDistance.merge(lots.get(i), hop, Math::max);
            }
        }

        Map<Integer, List<UUID>> byColumn = new LinkedHashMap<>();
        for (Map.Entry<UUID, Integer> entry : hopDistance.entrySet()) {
            int col = forward ? entry.getValue() : (maxHop - entry.getValue());
            byColumn.computeIfAbsent(col, ignored -> new ArrayList<>()).add(entry.getKey());
        }

        Map<UUID, DagNode> nodeMap = new LinkedHashMap<>();
        int maxRows = 1;
        for (Map.Entry<Integer, List<UUID>> colEntry : byColumn.entrySet()) {
            int col = colEntry.getKey();
            List<UUID> lotsInCol = colEntry.getValue();
            maxRows = Math.max(maxRows, lotsInCol.size());
            for (int row = 0; row < lotsInCol.size(); row++) {
                UUID lotId = lotsInCol.get(row);
                String code = view.lotCodes().getOrDefault(lotId, lotId.toString());
                boolean isFocus = lotId.equals(view.focusLot().id());
                int x = PAD_X + col * COL_STEP;
                int y = PAD_Y + row * ROW_STEP;
                String tooltip = code + " (" + lotId + ")" + (isFocus ? " [selected]" : "");
                nodeMap.put(lotId, new DagNode(
                        lotId, code, col, x, y, NODE_WIDTH, NODE_HEIGHT, isFocus, tooltip));
            }
        }

        Map<String, DagEdge> uniqueEdges = new LinkedHashMap<>();
        List<TracePathRow> pathRows = new ArrayList<>();
        int pathIndex = 1;
        for (TracePath path : view.trace().paths()) {
            List<UUID> lots = path.lotIds();
            List<UUID> events = path.eventIds();
            List<String> steps = new ArrayList<>();

            if (forward) {
                for (int i = 0; i < lots.size() - 1; i++) {
                    UUID from = lots.get(i);
                    UUID to = lots.get(i + 1);
                    String step = i < events.size()
                            ? view.processSteps().getOrDefault(events.get(i), "STEP")
                            : "STEP";
                    addEdge(uniqueEdges, nodeMap, view.lotCodes(), from, to, step);
                    if (i == 0) {
                        steps.add(view.lotCodes().getOrDefault(from, from.toString()));
                    }
                    steps.add("[" + step + "] -> " + view.lotCodes().getOrDefault(to, to.toString()));
                }
            } else {
                for (int i = lots.size() - 1; i > 0; i--) {
                    UUID from = lots.get(i);
                    UUID to = lots.get(i - 1);
                    int eventIndex = i - 1;
                    String step = eventIndex < events.size()
                            ? view.processSteps().getOrDefault(events.get(eventIndex), "STEP")
                            : "STEP";
                    addEdge(uniqueEdges, nodeMap, view.lotCodes(), from, to, step);
                    if (i == lots.size() - 1) {
                        steps.add(view.lotCodes().getOrDefault(from, from.toString()));
                    }
                    steps.add("[" + step + "] -> " + view.lotCodes().getOrDefault(to, to.toString()));
                }
            }
            if (!steps.isEmpty()) {
                pathRows.add(new TracePathRow(pathIndex++, List.copyOf(steps)));
            }
        }

        int width = Math.max(360, PAD_X * 2 + (maxHop + 1) * COL_STEP - (COL_STEP - NODE_WIDTH));
        int height = Math.max(120, PAD_Y * 2 + maxRows * ROW_STEP - (ROW_STEP - NODE_HEIGHT));
        return new TraceDag(
                width,
                height,
                List.copyOf(nodeMap.values()),
                List.copyOf(uniqueEdges.values()),
                List.copyOf(pathRows));
    }

    private static void addEdge(
            Map<String, DagEdge> uniqueEdges,
            Map<UUID, DagNode> nodeMap,
            Map<UUID, String> lotCodes,
            UUID from,
            UUID to,
            String step) {
        String key = from + "->" + to + ":" + step;
        if (uniqueEdges.containsKey(key)) {
            return;
        }
        DagNode fromNode = nodeMap.get(from);
        DagNode toNode = nodeMap.get(to);
        if (fromNode == null || toNode == null) {
            return;
        }
        int x1 = fromNode.x() + fromNode.width();
        int y1 = fromNode.y() + fromNode.height() / 2;
        int x2 = toNode.x();
        int y2 = toNode.y() + toNode.height() / 2;
        int labelX = (x1 + x2) / 2;
        int labelY = (y1 + y2) / 2 - 6;
        String tooltip = lotCodes.getOrDefault(from, from.toString())
                + " -> "
                + lotCodes.getOrDefault(to, to.toString())
                + " ("
                + step
                + ")";
        uniqueEdges.put(key, new DagEdge(step, x1, y1, x2, y2, labelX, labelY, tooltip));
    }
}
