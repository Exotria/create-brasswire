package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout.LayoutEdge;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout.LayoutNode;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout.LayoutResult;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout.RawEdge;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TraceFlowchartTest {

    private static NodeAddr n(int x) {
        return NodeAddr.of(new GridPos(x, 64, 0), 0);
    }

    private static void link(
            Map<NodeAddr, List<RawEdge>> up,
            Map<NodeAddr, List<RawEdge>> down,
            NodeAddr src,
            String srcPort,
            NodeAddr dst,
            String dstPort
    ) {
        RawEdge e = new RawEdge(src, srcPort, dst, dstPort, 0xD97706, false);
        up.computeIfAbsent(dst, k -> new ArrayList<>()).add(e);
        down.computeIfAbsent(src, k -> new ArrayList<>()).add(e);
    }

    @Test
    void boundedBfsRespectsHopWindowAndCountsTruncatedNeighbors() {
        Map<NodeAddr, List<RawEdge>> up = new HashMap<>();
        Map<NodeAddr, List<RawEdge>> down = new HashMap<>();
        // Linear chain: -4 -> -3 -> -2 -> -1 -> 0 -> 1 -> 2 -> 3 -> 4
        for (int i = -4; i < 4; i++) {
            link(up, down, n(i), "Out", n(i + 1), "In");
        }

        LayoutResult res = TraceFlowchartLayout.build(
                n(0),
                addr -> up.getOrDefault(addr, List.of()),
                addr -> down.getOrDefault(addr, List.of()),
                3, 3, 28
        );

        assertEquals(7, res.nodes().size(), "Should include -3..+3 (7 nodes) and exclude -4 and +4");
        assertEquals(-3, res.minColumn());
        assertEquals(3, res.maxColumn());
        assertEquals(n(0), res.nodes().get(res.centerIndex()).addr());
        assertEquals(0, res.nodes().get(res.centerIndex()).column());

        LayoutNode leftBoundary = res.nodes().stream().filter(x -> x.addr().equals(n(-3))).findFirst().orElseThrow();
        LayoutNode rightBoundary = res.nodes().stream().filter(x -> x.addr().equals(n(3))).findFirst().orElseThrow();
        assertEquals(1, leftBoundary.truncatedUp(), "-3 should report 1 truncated upstream neighbor (-4)");
        assertEquals(0, leftBoundary.truncatedDown());
        assertEquals(0, rightBoundary.truncatedUp());
        assertEquals(1, rightBoundary.truncatedDown(), "+3 should report 1 truncated downstream neighbor (+4)");

        // All edges in an acyclic forward chain must have backEdge == false
        assertEquals(6, res.edges().size());
        assertTrue(res.edges().stream().noneMatch(LayoutEdge::backEdge));
    }

    @Test
    void cycleEdgeIsFlaggedAsBackEdge() {
        Map<NodeAddr, List<RawEdge>> up = new HashMap<>();
        Map<NodeAddr, List<RawEdge>> down = new HashMap<>();
        // 0 -> 1 -> 2 -> 0 feedback loop
        link(up, down, n(0), "Out", n(1), "A");
        link(up, down, n(1), "Out", n(2), "A");
        link(up, down, n(2), "Out", n(0), "Feedback");

        LayoutResult res = TraceFlowchartLayout.build(
                n(0),
                addr -> up.getOrDefault(addr, List.of()),
                addr -> down.getOrDefault(addr, List.of()),
                3, 3, 28
        );

        assertEquals(3, res.nodes().size());
        assertEquals(3, res.edges().size());
        long backEdges = res.edges().stream().filter(LayoutEdge::backEdge).count();
        assertTrue(backEdges >= 1, "Feedback loop must produce at least one dashed back-edge");
    }

    @Test
    void nodeCapIsStrictlyEnforcedOnDenseFanOutGraphs() {
        Map<NodeAddr, List<RawEdge>> up = new HashMap<>();
        Map<NodeAddr, List<RawEdge>> down = new HashMap<>();
        for (int i = 1; i <= 50; i++) {
            link(up, down, n(0), "Out", n(i), "In");
            link(up, down, n(-i), "Out", n(0), "In" + i);
        }

        LayoutResult res = TraceFlowchartLayout.build(
                n(0),
                addr -> up.getOrDefault(addr, List.of()),
                addr -> down.getOrDefault(addr, List.of()),
                3, 3, 24
        );

        assertEquals(24, res.nodes().size(), "Hard cap of 24 nodes must be respected");
        LayoutNode center = res.nodes().get(res.centerIndex());
        assertTrue(center.truncatedUp() > 0, "Center should report omitted upstream nodes");
        assertTrue(center.truncatedDown() > 0, "Center should report omitted downstream nodes");
    }

    @Test
    void relativeOffsetFormattingUsesDistanceAndCardinalDirection() {
        GridPos origin = new GridPos(10, 64, 10);
        assertEquals("", TraceFlowchartLayout.formatRelativeOffset(origin, origin));
        assertEquals("(8m N)", TraceFlowchartLayout.formatRelativeOffset(origin, new GridPos(10, 64, 2)));
        assertEquals("(5m E)", TraceFlowchartLayout.formatRelativeOffset(origin, new GridPos(15, 64, 10)));
        assertEquals("(6m Up)", TraceFlowchartLayout.formatRelativeOffset(origin, new GridPos(11, 70, 10)));
    }
}
