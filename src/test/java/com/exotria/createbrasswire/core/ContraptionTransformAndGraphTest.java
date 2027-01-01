package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.graph.WireGraphConfig;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.graph.WireGraphHost;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContraptionTransformAndGraphTest {

    @Test
    void localRelativeOffsetsRotateCleanlyWhileCrossFrameRemainsPinned() {
        GridPos receiver = new GridPos(10, 5, 10);
        GridPos source = new GridPos(13, 6, 8); // offset = (+3, +1, -2)
        WireConnection localConn = WireConnection.local(
                NodeAddr.of(receiver, 4),
                NodeAddr.of(source, 2),
                "Out",
                0xFFAA00
        );
        WireConnection crossConn = WireConnection.crossFrame(
                NodeAddr.of(receiver, 4),
                NodeAddr.of(new GridPos(100, 70, -50), 1),
                "minecraft:overworld",
                "Out",
                0x00CCFF
        );

        Map<String, WireConnection> map = new LinkedHashMap<>();
        map.put("A", localConn);
        map.put("B", crossConn);

        // Rotate 90 deg CW around Y: (3, 1, -2) -> (2, 1, 3)
        boolean changed = OffsetTransformUtil.transformConnectionMap(
                map,
                offset -> OffsetTransformUtil.rotateOffsetY(offset, 1)
        );
        assertTrue(changed);
        assertEquals(new GridPos(2, 1, 3), map.get("A").sourceOffset());
        assertEquals(2, map.get("A").sourceSlot());
        assertEquals(new GridPos(100, 70, -50), map.get("B").absoluteSourcePos());

        // Three more 90-degree rotations return exactly to the original relative offset
        for (int i = 0; i < 3; i++) {
            OffsetTransformUtil.transformConnectionMap(map, offset -> OffsetTransformUtil.rotateOffsetY(offset, 1));
        }
        assertEquals(new GridPos(3, 1, -2), map.get("A").sourceOffset());

        // Mirror along X flips only X component
        OffsetTransformUtil.transformConnectionMap(map, offset -> OffsetTransformUtil.mirrorOffset(offset, true, false));
        assertEquals(new GridPos(-3, 1, -2), map.get("A").sourceOffset());

        // Zero offset (same-block jumper) stays unchanged under any rotation
        Map<String, WireConnection> jumper = new LinkedHashMap<>();
        jumper.put("In", WireConnection.local(NodeAddr.of(receiver, 1), NodeAddr.of(receiver, 0), "Out", 0xFFFFFF));
        assertFalse(OffsetTransformUtil.transformConnectionMap(jumper, o -> OffsetTransformUtil.rotateOffsetY(o, 1)));
        assertEquals(GridPos.ZERO, jumper.get("In").sourceOffset());
    }

    @Test
    void wireStyleBoundsAndWaypointAnchorRotationsHold() {
        List<com.exotria.createbrasswire.core.value.Vec3d> tooMany = new java.util.ArrayList<>();
        for (int i = 0; i < 25; i++) {
            tooMany.add(new com.exotria.createbrasswire.core.value.Vec3d(i + 0.5, 0.5, 0.5));
        }
        WireConnection clamped = WireConnection.local(
                NodeAddr.of(0, 0, 0, 0),
                NodeAddr.of(2, 0, 0, 0),
                "Out",
                0x38BDF8
        ).withVisuals(
                true,
                99.0f, // clamps to 4.0f
                -5.0f, // clamps to 0.0f
                new com.exotria.createbrasswire.core.value.Vec3d(0.9, 0.5, 0.1),
                new com.exotria.createbrasswire.core.value.Vec3d(0.2, 0.8, 0.5),
                tooMany
        );
        assertTrue(clamped.invisible());
        assertEquals(4.0f, clamped.thickness(), 1e-6f);
        assertEquals(0.0f, clamped.sag(), 1e-6f);
        assertEquals(WireConnection.MAX_WAYPOINTS, clamped.waypoints().size());

        // Rotate custom anchors & waypoints 90 deg CW around Y, then 3 more times back to identity
        WireConnection routed = WireConnection.local(
                NodeAddr.of(0, 0, 0, 0),
                NodeAddr.of(2, 0, 0, 0),
                "Out",
                0xD97706
        ).withVisuals(
                false,
                2.0f,
                0.0f,
                new com.exotria.createbrasswire.core.value.Vec3d(0.9, 0.5, 0.5), // +0.4 X from center
                new com.exotria.createbrasswire.core.value.Vec3d(0.5, 0.2, 0.1), // -0.4 Z from center
                List.of(new com.exotria.createbrasswire.core.value.Vec3d(2.5, 1.5, 0.5)) // +2 X, +1 Y from center
        );
        Map<String, WireConnection> map = new LinkedHashMap<>();
        map.put("A", routed);

        assertTrue(OffsetTransformUtil.transformConnectionMap(
                map,
                o -> OffsetTransformUtil.rotateOffsetY(o, 1),
                v -> OffsetTransformUtil.rotateVecY(v, 1)
        ));
        WireConnection rot1 = map.get("A");
        // (+0.4, 0, 0) -> (0, 0, +0.4) => anchor (0.5, 0.5, 0.9)
        assertEquals(0.5, rot1.receiverAnchor().x(), 1e-6);
        assertEquals(0.9, rot1.receiverAnchor().z(), 1e-6);
        // (0, -0.3, -0.4) -> (+0.4, -0.3, 0) => anchor (0.9, 0.2, 0.5)
        assertEquals(0.9, rot1.sourceAnchor().x(), 1e-6);
        assertEquals(0.5, rot1.sourceAnchor().z(), 1e-6);
        // Waypoint (+2, +1, 0) -> (0, +1, +2) => (0.5, 1.5, 2.5)
        assertEquals(0.5, rot1.waypoints().get(0).x(), 1e-6);
        assertEquals(1.5, rot1.waypoints().get(0).y(), 1e-6);
        assertEquals(2.5, rot1.waypoints().get(0).z(), 1e-6);
        assertEquals(2.0f, rot1.thickness(), 1e-6f);
        assertEquals(0.0f, rot1.sag(), 1e-6f);

        for (int i = 0; i < 3; i++) {
            OffsetTransformUtil.transformConnectionMap(
                    map,
                    o -> OffsetTransformUtil.rotateOffsetY(o, 1),
                    v -> OffsetTransformUtil.rotateVecY(v, 1)
            );
        }
        WireConnection back = map.get("A");
        assertEquals(0.9, back.receiverAnchor().x(), 1e-6);
        assertEquals(0.5, back.receiverAnchor().z(), 1e-6);
        assertEquals(2.5, back.waypoints().get(0).x(), 1e-6);
        assertEquals(0.5, back.waypoints().get(0).z(), 1e-6);
    }

    @Test
    void contraptionScopedGraphEvaluatesMultiSlotChainAcrossLocalOffsets() {
        Map<NodeAddr, WireNode> nodes = new HashMap<>();
        long[] tick = {0L};
        WireGraphHost contraptionHost = new WireGraphHost() {
            @Override public long getCurrentTick() { return tick[0]; }
            @Override public boolean isPositionLoaded(GridPos pos) { return true; }
            @Override public WireNode getNode(NodeAddr addr) { return nodes.get(addr); }
            @Override public long getScopeKey(GridPos pos) { return 42L; } // Single contraption scope
            @Override public void markNodeChanged(NodeAddr addr) {}
            @Override public void pruneConnection(NodeAddr receiverAddr, String inputPortId) {}
        };
        WireGraphEngine engine = new WireGraphEngine(contraptionHost, () -> WireGraphConfig.DEFAULT);

        // Slot 0 at (0,0,0): moving Vehicle Sensor outputting Speed = 12.5
        SimpleOutputNode sensor = new SimpleOutputNode("Speed", WireValue.ofNumber(12.5));
        NodeAddr sensorAddr = NodeAddr.of(0, 0, 0, 0);

        // Slot 4 at (2,0,-1): gain multiplier (Speed * 2.0)
        GainNode multiplier = new GainNode(2.0);
        NodeAddr multAddr = NodeAddr.of(2, 0, -1, 4);
        multiplier.connections.put("A", WireConnection.local(multAddr, sensorAddr, "Speed", 0x38BDF8));

        // Slot 5 at SAME block (2,0,-1): second stage (Out + 5.0) via same-block jumper
        OffsetNode adder = new OffsetNode(5.0);
        NodeAddr addAddr = NodeAddr.of(2, 0, -1, 5);
        adder.connections.put("A", WireConnection.local(addAddr, multAddr, "Out", 0x4ADE80));

        nodes.put(sensorAddr, sensor);
        nodes.put(multAddr, multiplier);
        nodes.put(addAddr, adder);

        engine.registerNode(sensorAddr, sensor);
        engine.registerNode(multAddr, multiplier);
        engine.registerNode(addAddr, adder);
        engine.scheduleDirty(multAddr);

        tick[0] = 1L;
        engine.tick();
        assertEquals(25.0, multiplier.getOutputValue("Out").asNumber(), 1e-6);
        assertEquals(30.0, adder.getOutputValue("Out").asNumber(), 1e-6);

        // Live sensor update propagates in a single tick
        sensor.value = WireValue.ofNumber(20.0);
        engine.notifyOutputsChanged(sensorAddr);
        tick[0] = 2L;
        engine.tick();
        assertEquals(40.0, multiplier.getOutputValue("Out").asNumber(), 1e-6);
        assertEquals(45.0, adder.getOutputValue("Out").asNumber(), 1e-6);
    }

    @Test
    void threeByThreeSlotRemapIsBijectionUnderRotationAndMirrorAndRemapsSameBlockJumpers() {
        // 1. FLOOR rotated 90 deg CW around Y: (x, y, z) -> (-z, y, x)
        // Slot 0 = (col=0, row=0) -> u=-5/16, v=-5/16 -> rotated (+5/16, -5/16) -> col=2, row=0 -> slot 2!
        int[] floorCw = OffsetTransformUtil.computeSlotRemap(
                com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.FLOOR,
                com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.FLOOR,
                v -> OffsetTransformUtil.rotateVecY(v, 1)
        );
        assertEquals(2, floorCw[0]);
        assertEquals(4, floorCw[4]); // center stays center
        assertEquals(8, floorCw[2]);
        assertEquals(6, floorCw[8]);
        assertEquals(0, floorCw[6]);

        // Applying 4 quarter-turns returns every slot to its original index
        int[] composed = {0, 1, 2, 3, 4, 5, 6, 7, 8};
        for (int turn = 0; turn < 4; turn++) {
            int[] next = new int[9];
            for (int i = 0; i < 9; i++) {
                next[i] = floorCw[composed[i]];
            }
            composed = next;
        }
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8}, composed);

        // 2. WALL_SOUTH rotated 90 deg CW becomes WALL_WEST; findBeforeSurface infers WALL_SOUTH
        java.util.function.UnaryOperator<com.exotria.createbrasswire.core.value.Vec3d> rotCw =
                v -> OffsetTransformUtil.rotateVecY(v, 1);
        assertEquals(
                com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.WALL_SOUTH,
                OffsetTransformUtil.findBeforeSurface(
                        com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.WALL_WEST,
                        rotCw
                )
        );

        // 3. Mirror across X (flip X) on WALL_SOUTH reverses columns: col 0 <-> col 2, preserving row
        int[] wallMirrorX = OffsetTransformUtil.computeSlotRemap(
                com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.WALL_SOUTH,
                com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface.WALL_SOUTH,
                v -> new com.exotria.createbrasswire.core.value.Vec3d(-v.x(), v.y(), v.z())
        );
        assertEquals(2, wallMirrorX[0]);
        assertEquals(1, wallMirrorX[1]);
        assertEquals(0, wallMirrorX[2]);
        assertEquals(8, wallMirrorX[6]);

        // 4. Same-block jumper connection (sourceOffset == ZERO) remaps sourceSlot cleanly;
        //    external connection (sourceOffset != ZERO) leaves external sourceSlot untouched
        Map<String, WireConnection> conns = new LinkedHashMap<>();
        conns.put("A", WireConnection.local(NodeAddr.of(0, 0, 0, 4), NodeAddr.of(0, 0, 0, 0), "Out", 0xD9A441));
        conns.put("B", WireConnection.local(NodeAddr.of(0, 0, 0, 4), NodeAddr.of(2, 0, 0, 0), "Out", 0xD9A441));
        assertTrue(OffsetTransformUtil.remapSameBlockSourceSlots(conns, floorCw));
        assertEquals(2, conns.get("A").sourceSlot());
        assertEquals(0, conns.get("B").sourceSlot());
    }

    @Test
    void contraptionLampAndFxParityEvaluatesViaPureCoreHelpers() {
        Map<NodeAddr, WireNode> nodes = new HashMap<>();
        long[] tick = {0L};
        WireGraphHost host = new WireGraphHost() {
            @Override public long getCurrentTick() { return tick[0]; }
            @Override public boolean isPositionLoaded(GridPos pos) { return true; }
            @Override public WireNode getNode(NodeAddr addr) { return nodes.get(addr); }
            @Override public long getScopeKey(GridPos pos) { return 77L; }
            @Override public void markNodeChanged(NodeAddr addr) {}
            @Override public void pruneConnection(NodeAddr receiverAddr, String inputPortId) {}
        };
        WireGraphEngine engine = new WireGraphEngine(host, () -> WireGraphConfig.DEFAULT);

        SimpleOutputNode lightSrc = new SimpleOutputNode("Out", WireValue.ofNumber(12.0));
        SimpleOutputNode colorSrc = new SimpleOutputNode("Out", WireValue.ofString("#38BDF8"));
        NodeAddr lightAddr = NodeAddr.of(0, 0, 0, 0);
        NodeAddr colorAddr = NodeAddr.of(0, 0, 0, 1);
        NodeAddr lampAddr = NodeAddr.of(1, 0, 0, 0);
        NodeAddr fxAddr = NodeAddr.of(1, 0, 0, 4);

        int[] lampResult = {0, 0};
        WireNode lampSink = new WireNode() {
            final Map<String, WireConnection> conns = Map.of(
                    "Light", WireConnection.local(lampAddr, lightAddr, "Out", 0xF59E0B),
                    "Color", WireConnection.local(lampAddr, colorAddr, "Out", 0x38BDF8)
            );
            final Map<String, WireValue> cache = new HashMap<>();
            @Override public List<PortSpec> getPorts() {
                return List.of(PortSpec.anyInput("Active"), PortSpec.anyInput("Color"), PortSpec.numberInput("Light", 15.0));
            }
            @Override public WireValue getOutputValue(String id) { return WireValue.ZERO; }
            @Override public Map<String, WireConnection> getInputConnections() { return conns; }
            @Override public WireValue getCachedInputValue(String id) { return cache.get(id); }
            @Override public void setCachedInputValue(String id, WireValue v) { cache.put(id, v); }
            @Override public WireValue getConstantOverride(String id) { return null; }
            @Override public boolean evaluate(WireEvaluationContext ctx) {
                lampResult[0] = com.exotria.createbrasswire.core.value.WireColor.resolveLampLightLevel(
                        ctx.isConnected("Active"), ctx.getInput("Active").asBoolean(),
                        ctx.isConnected("Light"), ctx.getInput("Light").asNumber());
                lampResult[1] = com.exotria.createbrasswire.core.value.WireColor.decodeRgb(
                        ctx.getInput("Color"), 0xF59E0B);
                return false;
            }
        };

        double[] fxRate = {0.0};
        int[] fxColor = {0};
        WireNode fxSink = new WireNode() {
            final Map<String, WireConnection> conns = Map.of(
                    "Rate", WireConnection.local(fxAddr, lightAddr, "Out", 0xF59E0B),
                    "Color", WireConnection.local(fxAddr, colorAddr, "Out", 0x38BDF8)
            );
            final Map<String, WireValue> cache = new HashMap<>();
            @Override public List<PortSpec> getPorts() {
                return com.exotria.createbrasswire.core.fx.FxEmitterSpec.portsForMode(
                        com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode.PARTICLES);
            }
            @Override public WireValue getOutputValue(String id) { return WireValue.ZERO; }
            @Override public Map<String, WireConnection> getInputConnections() { return conns; }
            @Override public WireValue getCachedInputValue(String id) { return cache.get(id); }
            @Override public void setCachedInputValue(String id, WireValue v) { cache.put(id, v); }
            @Override public WireValue getConstantOverride(String id) { return null; }
            @Override public boolean evaluate(WireEvaluationContext ctx) {
                fxRate[0] = com.exotria.createbrasswire.core.fx.FxEmitterSpec.clampRateHz(ctx.getInput("Rate").asNumber());
                fxColor[0] = com.exotria.createbrasswire.core.fx.FxEmitterSpec.decodeColor(ctx.getInput("Color"), 0);
                return false;
            }
        };

        nodes.put(lightAddr, lightSrc);
        nodes.put(colorAddr, colorSrc);
        nodes.put(lampAddr, lampSink);
        nodes.put(fxAddr, fxSink);
        engine.registerNode(lightAddr, lightSrc);
        engine.registerNode(colorAddr, colorSrc);
        engine.registerNode(lampAddr, lampSink);
        engine.registerNode(fxAddr, fxSink);
        engine.scheduleDirty(lampAddr);
        engine.scheduleDirty(fxAddr);

        tick[0] = 1L;
        engine.tick();
        assertEquals(12, lampResult[0]);
        assertEquals(0x38BDF8, lampResult[1]);
        assertEquals(12.0, fxRate[0], 1e-6);
        assertEquals(0x38BDF8, fxColor[0]);
    }

    private static final class SimpleOutputNode implements WireNode {
        final String portId;
        WireValue value;
        SimpleOutputNode(String portId, WireValue value) { this.portId = portId; this.value = value; }
        @Override public List<PortSpec> getPorts() { return List.of(PortSpec.numberOutput(portId)); }
        @Override public WireValue getOutputValue(String id) { return portId.equals(id) ? value : WireValue.ZERO; }
        @Override public Map<String, WireConnection> getInputConnections() { return Collections.emptyMap(); }
        @Override public WireValue getCachedInputValue(String id) { return null; }
        @Override public void setCachedInputValue(String id, WireValue v) {}
        @Override public WireValue getConstantOverride(String id) { return null; }
        @Override public boolean evaluate(WireEvaluationContext context) { return false; }
    }

    private static final class GainNode implements WireNode {
        final double gain;
        final Map<String, WireConnection> connections = new LinkedHashMap<>();
        final Map<String, WireValue> cached = new LinkedHashMap<>();
        WireValue out = WireValue.ZERO;
        GainNode(double gain) { this.gain = gain; }
        @Override public List<PortSpec> getPorts() { return List.of(PortSpec.numberInput("A", 0), PortSpec.numberOutput("Out")); }
        @Override public WireValue getOutputValue(String id) { return out; }
        @Override public Map<String, WireConnection> getInputConnections() { return connections; }
        @Override public WireValue getCachedInputValue(String id) { return cached.get(id); }
        @Override public void setCachedInputValue(String id, WireValue v) { cached.put(id, v); }
        @Override public WireValue getConstantOverride(String id) { return null; }
        @Override public boolean evaluate(WireEvaluationContext context) {
            WireValue next = WireValue.ofNumber(context.getInput("A").asNumber() * gain);
            boolean changed = !next.equals(out);
            out = next;
            return changed;
        }
    }

    private static final class OffsetNode implements WireNode {
        final double delta;
        final Map<String, WireConnection> connections = new LinkedHashMap<>();
        final Map<String, WireValue> cached = new LinkedHashMap<>();
        WireValue out = WireValue.ZERO;
        OffsetNode(double delta) { this.delta = delta; }
        @Override public List<PortSpec> getPorts() { return List.of(PortSpec.numberInput("A", 0), PortSpec.numberOutput("Out")); }
        @Override public WireValue getOutputValue(String id) { return out; }
        @Override public Map<String, WireConnection> getInputConnections() { return connections; }
        @Override public WireValue getCachedInputValue(String id) { return cached.get(id); }
        @Override public void setCachedInputValue(String id, WireValue v) { cached.put(id, v); }
        @Override public WireValue getConstantOverride(String id) { return null; }
        @Override public boolean evaluate(WireEvaluationContext context) {
            WireValue next = WireValue.ofNumber(context.getInput("A").asNumber() + delta);
            boolean changed = !next.equals(out);
            out = next;
            return changed;
        }
    }
}
