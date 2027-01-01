package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Function;

/**
 * Pure-Java bounded bidirectional BFS and left-to-right topological column layout engine for the
 * Brass Toolgun's {@code Trace / Inspect} Live Network Flowchart.
 *
 * <p>Guarantees strict hop and node caps ({@code <= 3} hops upstream/downstream, {@code <= 28} nodes)
 * so inspecting a massive factory or airship never builds an unbounded graph, detects cycle/feedback
 * back-edges for dashed-underneath rendering, and counts omitted neighbors for {@code [+N more]}
 * truncation badges.
 */
public final class TraceFlowchartLayout {

    public static final int DEFAULT_MAX_HOPS_UP = 3;
    public static final int DEFAULT_MAX_HOPS_DOWN = 3;
    public static final int DEFAULT_MAX_NODES = 28;

    /** Directed wire edge between two addressed nodes. */
    public record RawEdge(
            NodeAddr source,
            String sourcePort,
            NodeAddr target,
            String targetPort,
            int colorRgb,
            boolean unloadedSource
    ) {}

    /** Laid-out node inside the bounded flowchart window. */
    public record LayoutNode(
            int index,
            NodeAddr addr,
            int column,
            int row,
            int truncatedUp,
            int truncatedDown
    ) {}

    /** Laid-out directed edge with feedback back-edge flag. */
    public record LayoutEdge(
            int edgeId,
            int sourceIndex,
            String sourcePort,
            int targetIndex,
            String targetPort,
            int colorRgb,
            boolean backEdge,
            boolean unloadedSource
    ) {}

    /** Complete immutable layout result for one bounded trace window. */
    public record LayoutResult(
            int centerIndex,
            int minColumn,
            int maxColumn,
            List<LayoutNode> nodes,
            List<LayoutEdge> edges
    ) {}

    private TraceFlowchartLayout() {}

    /**
     * Runs a balanced bidirectional BFS around {@code center}, assigns left-to-right columns
     * ({@code -maxHopsUp .. 0 .. +maxHopsDown}), orders rows within each column to reduce crossings,
     * and classifies cycle/feedback edges as {@code backEdge = true}.
     */
    public static LayoutResult build(
            NodeAddr center,
            Function<NodeAddr, List<RawEdge>> upstreamEdgesProvider,
            Function<NodeAddr, List<RawEdge>> downstreamEdgesProvider,
            int maxHopsUp,
            int maxHopsDown,
            int maxNodes
    ) {
        if (center == null) {
            return new LayoutResult(0, 0, 0, List.of(), List.of());
        }
        int capUp = Math.max(0, maxHopsUp);
        int capDown = Math.max(0, maxHopsDown);
        int capNodes = Math.max(1, maxNodes);

        Map<NodeAddr, Integer> columnByNode = new LinkedHashMap<>();
        columnByNode.put(center, 0);

        Queue<NodeAddr> upQueue = new ArrayDeque<>();
        Queue<NodeAddr> downQueue = new ArrayDeque<>();
        Map<NodeAddr, Integer> upDepth = new HashMap<>();
        Map<NodeAddr, Integer> downDepth = new HashMap<>();
        upQueue.add(center);
        downQueue.add(center);
        upDepth.put(center, 0);
        downDepth.put(center, 0);

        // Cache queried edge lists per discovered node so providers are invoked at most once per node
        Map<NodeAddr, List<RawEdge>> upCache = new HashMap<>();
        Map<NodeAddr, List<RawEdge>> downCache = new HashMap<>();

        // Alternate expanding one upstream frontier node and one downstream frontier node
        // so neither side starves the maxNodes budget on dense graphs.
        boolean expandUpTurn = true;
        while ((!upQueue.isEmpty() || !downQueue.isEmpty()) && columnByNode.size() < capNodes) {
            if (expandUpTurn && !upQueue.isEmpty()) {
                NodeAddr cur = upQueue.poll();
                int d = upDepth.getOrDefault(cur, 0);
                if (d < capUp) {
                    List<RawEdge> incoming = safeList(upCache.computeIfAbsent(cur, upstreamEdgesProvider));
                    for (RawEdge edge : incoming) {
                        NodeAddr src = edge.source();
                        if (src == null) continue;
                        if (!columnByNode.containsKey(src)) {
                            if (columnByNode.size() >= capNodes) break;
                            columnByNode.put(src, -(d + 1));
                            upDepth.put(src, d + 1);
                            upQueue.add(src);
                        }
                    }
                }
            } else if (!downQueue.isEmpty()) {
                NodeAddr cur = downQueue.poll();
                int d = downDepth.getOrDefault(cur, 0);
                if (d < capDown) {
                    List<RawEdge> outgoing = safeList(downCache.computeIfAbsent(cur, downstreamEdgesProvider));
                    for (RawEdge edge : outgoing) {
                        NodeAddr dst = edge.target();
                        if (dst == null) continue;
                        if (!columnByNode.containsKey(dst)) {
                            if (columnByNode.size() >= capNodes) break;
                            columnByNode.put(dst, d + 1);
                            downDepth.put(dst, d + 1);
                            downQueue.add(dst);
                        }
                    }
                }
            }
            expandUpTurn = !expandUpTurn;
        }

        // Collect all edges whose endpoints are inside the discovered window, plus count omitted neighbors
        Set<NodeAddr> included = columnByNode.keySet();
        Map<NodeAddr, Set<NodeAddr>> omittedUp = new HashMap<>();
        Map<NodeAddr, Set<NodeAddr>> omittedDown = new HashMap<>();
        List<RawEdge> internalEdges = new ArrayList<>();
        Set<String> seenEdgeKeys = new LinkedHashSet<>();

        for (NodeAddr addr : included) {
            List<RawEdge> incoming = safeList(upCache.computeIfAbsent(addr, upstreamEdgesProvider));
            for (RawEdge e : incoming) {
                if (e.source() == null || e.target() == null) continue;
                if (included.contains(e.source()) && included.contains(e.target())) {
                    String key = edgeKey(e);
                    if (seenEdgeKeys.add(key)) {
                        internalEdges.add(e);
                    }
                } else if (!included.contains(e.source())) {
                    omittedUp.computeIfAbsent(addr, k -> new LinkedHashSet<>()).add(e.source());
                }
            }

            List<RawEdge> outgoing = safeList(downCache.computeIfAbsent(addr, downstreamEdgesProvider));
            for (RawEdge e : outgoing) {
                if (e.source() == null || e.target() == null) continue;
                if (included.contains(e.source()) && included.contains(e.target())) {
                    String key = edgeKey(e);
                    if (seenEdgeKeys.add(key)) {
                        internalEdges.add(e);
                    }
                } else if (!included.contains(e.target())) {
                    omittedDown.computeIfAbsent(addr, k -> new LinkedHashSet<>()).add(e.target());
                }
            }
        }

        // Group nodes by column and sort rows deterministically
        int minCol = 0;
        int maxCol = 0;
        Map<Integer, List<NodeAddr>> byCol = new HashMap<>();
        for (Map.Entry<NodeAddr, Integer> entry : columnByNode.entrySet()) {
            int col = entry.getValue();
            minCol = Math.min(minCol, col);
            maxCol = Math.max(maxCol, col);
            byCol.computeIfAbsent(col, k -> new ArrayList<>()).add(entry.getKey());
        }

        // Initial deterministic sort per column (center first in col 0, otherwise by NodeAddr)
        Comparator<NodeAddr> addrCmp = Comparator
                .comparingInt((NodeAddr a) -> a.pos().x())
                .thenComparingInt(a -> a.pos().y())
                .thenComparingInt(a -> a.pos().z())
                .thenComparingInt(NodeAddr::slot);

        for (Map.Entry<Integer, List<NodeAddr>> colEntry : byCol.entrySet()) {
            List<NodeAddr> list = colEntry.getValue();
            list.sort((a, b) -> {
                if (a.equals(center)) return -1;
                if (b.equals(center)) return 1;
                return addrCmp.compare(a, b);
            });
        }

        // Simple 1-pass barycenter refinement outward from column 0 to reduce wire crossings
        Map<NodeAddr, Integer> rowIndex = new HashMap<>();
        assignRows(byCol, rowIndex);
        Map<NodeAddr, List<NodeAddr>> outAdj = new HashMap<>();
        Map<NodeAddr, List<NodeAddr>> inAdj = new HashMap<>();
        for (RawEdge e : internalEdges) {
            outAdj.computeIfAbsent(e.source(), k -> new ArrayList<>()).add(e.target());
            inAdj.computeIfAbsent(e.target(), k -> new ArrayList<>()).add(e.source());
        }
        for (int col = -1; col >= minCol; col--) {
            sortColumnByNeighborBarycenter(byCol.get(col), outAdj, columnByNode, col + 1, rowIndex, addrCmp);
            assignRows(byCol, rowIndex);
        }
        for (int col = 1; col <= maxCol; col++) {
            sortColumnByNeighborBarycenter(byCol.get(col), inAdj, columnByNode, col - 1, rowIndex, addrCmp);
            assignRows(byCol, rowIndex);
        }

        // Build final indexed node & edge lists
        List<LayoutNode> layoutNodes = new ArrayList<>(included.size());
        Map<NodeAddr, Integer> indexByNode = new HashMap<>();
        int centerIndex = 0;

        for (int col = minCol; col <= maxCol; col++) {
            List<NodeAddr> colNodes = byCol.getOrDefault(col, List.of());
            for (int r = 0; r < colNodes.size(); r++) {
                NodeAddr addr = colNodes.get(r);
                int idx = layoutNodes.size();
                indexByNode.put(addr, idx);
                if (addr.equals(center)) {
                    centerIndex = idx;
                }
                int tUp = omittedUp.getOrDefault(addr, Set.of()).size();
                int tDown = omittedDown.getOrDefault(addr, Set.of()).size();
                layoutNodes.add(new LayoutNode(idx, addr, col, r, tUp, tDown));
            }
        }

        List<LayoutEdge> layoutEdges = new ArrayList<>(internalEdges.size());
        int edgeId = 0;
        for (RawEdge e : internalEdges) {
            Integer srcIdx = indexByNode.get(e.source());
            Integer dstIdx = indexByNode.get(e.target());
            if (srcIdx == null || dstIdx == null) {
                continue;
            }
            int srcCol = columnByNode.get(e.source());
            int dstCol = columnByNode.get(e.target());
            boolean backEdge = srcCol >= dstCol;
            layoutEdges.add(new LayoutEdge(
                    edgeId++,
                    srcIdx,
                    e.sourcePort() == null ? "" : e.sourcePort(),
                    dstIdx,
                    e.targetPort() == null ? "" : e.targetPort(),
                    e.colorRgb() & 0xFFFFFF,
                    backEdge,
                    e.unloadedSource()
            ));
        }

        return new LayoutResult(centerIndex, minCol, maxCol, List.copyOf(layoutNodes), List.copyOf(layoutEdges));
    }

    /**
     * Formats a concise relative distance & cardinal direction suffix from {@code origin} to {@code target}
     * (e.g. {@code "(8m N)"}, {@code "(4m Up)"}, or {@code ""} when on the same block).
     */
    public static String formatRelativeOffset(GridPos origin, GridPos target) {
        if (origin == null || target == null || origin.equals(target)) {
            return "";
        }
        int dx = target.x() - origin.x();
        int dy = target.y() - origin.y();
        int dz = target.z() - origin.z();
        int dist = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (dist <= 0) {
            return "";
        }
        String dir;
        if (Math.abs(dy) > Math.max(Math.abs(dx), Math.abs(dz))) {
            dir = dy > 0 ? "Up" : "Dn";
        } else if (Math.abs(dx) >= Math.abs(dz)) {
            dir = dx > 0 ? "E" : "W";
        } else {
            dir = dz > 0 ? "S" : "N";
        }
        return "(" + dist + "m " + dir + ")";
    }

    private static void assignRows(Map<Integer, List<NodeAddr>> byCol, Map<NodeAddr, Integer> rowIndex) {
        rowIndex.clear();
        for (List<NodeAddr> col : byCol.values()) {
            for (int i = 0; i < col.size(); i++) {
                rowIndex.put(col.get(i), i);
            }
        }
    }

    private static void sortColumnByNeighborBarycenter(
            List<NodeAddr> colNodes,
            Map<NodeAddr, List<NodeAddr>> adj,
            Map<NodeAddr, Integer> colMap,
            int refCol,
            Map<NodeAddr, Integer> rowIndex,
            Comparator<NodeAddr> tieBreak
    ) {
        if (colNodes == null || colNodes.size() <= 1) {
            return;
        }
        Map<NodeAddr, Double> score = new HashMap<>();
        for (NodeAddr n : colNodes) {
            List<NodeAddr> neighbors = adj.getOrDefault(n, List.of());
            double sum = 0.0;
            int cnt = 0;
            for (NodeAddr nb : neighbors) {
                if (colMap.getOrDefault(nb, Integer.MIN_VALUE) == refCol && rowIndex.containsKey(nb)) {
                    sum += rowIndex.get(nb);
                    cnt++;
                }
            }
            score.put(n, cnt > 0 ? sum / cnt : Double.MAX_VALUE);
        }
        colNodes.sort((a, b) -> {
            int c = Double.compare(score.get(a), score.get(b));
            return c != 0 ? c : tieBreak.compare(a, b);
        });
    }

    private static List<RawEdge> safeList(List<RawEdge> list) {
        return list == null ? List.of() : list;
    }

    private static String edgeKey(RawEdge e) {
        return e.source() + ":" + e.sourcePort() + "->" + e.target() + ":" + e.targetPort();
    }
}
