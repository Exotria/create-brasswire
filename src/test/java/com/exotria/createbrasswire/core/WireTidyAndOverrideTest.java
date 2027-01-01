package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.graph.WireGraphConfig;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.graph.WireGraphHost;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.port.WireTidyRouter;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WireTidyAndOverrideTest {

    @Test
    void tidyRouterHugsFloorAndAvoidsSolidPillarObstacle() {
        GridPos start = new GridPos(0, 1, 0);
        GridPos end = new GridPos(4, 1, 0);

        // Floor at y=0 plus a solid pillar right in the direct line at (2, 1, 0)
        Set<GridPos> solids = new HashSet<>();
        for (int x = -2; x <= 6; x++) {
            for (int z = -2; z <= 2; z++) {
                solids.add(new GridPos(x, 0, z));
            }
        }
        solids.add(new GridPos(2, 1, 0));

        WireTidyRouter.RouteResult result = WireTidyRouter.route(start, end, solids::contains, 0);
        assertFalse(result.usedFallback(), "Should find clean detour around single pillar");
        assertFalse(result.waypoints().isEmpty(), "Detour around pillar must emit 90-degree corner waypoints");
        assertTrue(result.waypoints().size() <= WireConnection.MAX_WAYPOINTS);

        // Every projected corner waypoint should hug close to the floor (y near 0.06)
        for (Vec3d wp : result.waypoints()) {
            assertEquals(0.06, wp.y(), 0.02, "Corner waypoint should hug floor surface");
        }
    }

    @Test
    void tidyRouterBraidsParallelWiresDistinctlyAndFallsBackWhenBlocked() {
        GridPos start = new GridPos(0, 1, 0);
        GridPos end = new GridPos(3, 1, 3);
        Set<GridPos> floor = new HashSet<>();
        for (int x = -2; x <= 5; x++) {
            for (int z = -2; z <= 5; z++) {
                floor.add(new GridPos(x, 0, z));
            }
        }

        WireTidyRouter.RouteResult r0 = WireTidyRouter.route(start, end, floor::contains, 0);
        WireTidyRouter.RouteResult r1 = WireTidyRouter.route(start, end, floor::contains, 1);
        assertFalse(r0.waypoints().isEmpty());
        assertFalse(r1.waypoints().isEmpty());
        assertNotEquals(r0.waypoints().get(0), r1.waypoints().get(0),
                "Parallel braided wires should offset cleanly without overlapping");

        // Tiny expansion budget forces fallback to crisp 2-bend L-path
        WireTidyRouter.RouteResult fb = WireTidyRouter.route(
                new GridPos(0, 0, 0), new GridPos(12, 4, 10), p -> true, 0, 16);
        assertTrue(fb.usedFallback(), "Tight budget through solid wall must trigger fallback");
        assertEquals(2, fb.waypoints().size(), "3D diagonal fallback should emit 2-bend L-path");
    }

    @Test
    void wireConnectionMutatorsPreserveOtherFields() {
        WireConnection base = WireConnection.local(new GridPos(0, 0, 0), new GridPos(2, 0, 0), "Out", 0xD97706);
        WireConnection concealed = base.withInvisible(true);
        assertTrue(concealed.invisible());
        assertEquals(base.colorRgb(), concealed.colorRgb());
        assertEquals(base.sourceOffset(), concealed.sourceOffset());

        WireConnection styled = concealed.withStyle(0x38BDF8, 2.5f, 0.0f);
        assertTrue(styled.invisible());
        assertEquals(0x38BDF8, styled.colorRgb());
        assertEquals(2.5f, styled.thickness(), 1e-5f);
        assertEquals(0.0f, styled.sag(), 1e-5f);

        WireConnection tidied = styled.withWaypointsAndSag(List.of(new Vec3d(1.0, 0.06, 0.5)), 0.0f);
        assertEquals(1, tidied.waypoints().size());
        assertEquals(0.0f, tidied.sag(), 1e-5f);
    }

    @Test
    void signalOverrideSpoofsDownstreamInputAndRestoresCleanlyOnClear() {
        Map<NodeAddr, WireNode> world = new HashMap<>();
        WireGraphHost host = new WireGraphHost() {
            long tick = 1L;
            @Override public boolean isPositionLoaded(GridPos pos) { return true; }
            @Override public WireNode getNode(NodeAddr addr) { return world.get(addr); }
            @Override public long getScopeKey(GridPos pos) { return 0L; }
            @Override public long getCurrentTick() { return tick; }
            @Override public void pruneConnection(NodeAddr receiverAddr, String inputPortId) {}
            @Override public void markNodeChanged(NodeAddr addr) {}
        };
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        NodeAddr srcAddr = NodeAddr.of(new GridPos(0, 0, 0), 0);
        NodeAddr dstAddr = NodeAddr.of(new GridPos(1, 0, 0), 0);

        StubNode src = new StubNode(List.of(PortSpec.numberOutput("Altitude")), WireValue.ofNumber(12.0));
        StubNode dst = new StubNode(List.of(PortSpec.numberInput("In"), PortSpec.numberOutput("Out")), WireValue.ZERO);
        dst.conns.put("In", WireConnection.local(dstAddr, srcAddr, "Altitude", 0xD97706));

        world.put(srcAddr, src);
        world.put(dstAddr, dst);
        engine.registerNode(srcAddr, src);
        engine.registerNode(dstAddr, dst);
        engine.scheduleDirty(dstAddr);
        engine.tick();
        assertEquals(12.0, dst.out.asNumber(), 1e-6);

        // Force Altitude = 100.0 without touching sensor's real output
        engine.setPortOverride(srcAddr, "Altitude", WireValue.ofNumber(100.0));
        assertTrue(engine.hasAnyOverrideForNode(srcAddr));
        engine.tick();
        assertEquals(100.0, dst.out.asNumber(), 1e-6);
        assertEquals(12.0, src.out.asNumber(), 1e-6, "Underlying sensor output must remain untouched");

        // Clear override -> immediately restores live sensor value (12.0)
        assertTrue(engine.clearPortOverride(srcAddr, "Altitude"));
        assertFalse(engine.hasAnyOverrideForNode(srcAddr));
        engine.tick();
        assertEquals(12.0, dst.out.asNumber(), 1e-6);
    }

    private static final class StubNode implements WireNode {
        final List<PortSpec> ports;
        final Map<String, WireConnection> conns = new HashMap<>();
        final Map<String, WireValue> cached = new HashMap<>();
        WireValue out;

        StubNode(List<PortSpec> ports, WireValue initialOut) {
            this.ports = ports;
            this.out = initialOut;
        }

        @Override public List<PortSpec> getPorts() { return ports; }
        @Override public WireValue getOutputValue(String portId) { return out; }
        @Override public Map<String, WireConnection> getInputConnections() { return conns; }
        @Override public WireValue getCachedInputValue(String inputPortId) { return cached.get(inputPortId); }
        @Override public void setCachedInputValue(String inputPortId, WireValue value) { cached.put(inputPortId, value); }
        @Override public WireValue getConstantOverride(String inputPortId) { return null; }
        @Override public boolean evaluate(WireEvaluationContext ctx) {
            WireValue next = ctx.getInput("In");
            boolean changed = !next.equals(out);
            out = next;
            return changed;
        }
    }
}
