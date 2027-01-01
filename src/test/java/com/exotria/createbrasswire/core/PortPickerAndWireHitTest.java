package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.port.WireRayHitTest;
import com.exotria.createbrasswire.core.tool.PortPickerModel;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PortPickerAndWireHitTest {

    private static final class StubNode implements WireNode {
        private final List<PortSpec> ports;
        private final Map<String, WireConnection> conns = new LinkedHashMap<>();

        StubNode(List<PortSpec> ports) {
            this.ports = ports;
        }

        void wire(String portId) {
            conns.put(portId, WireConnection.local(GridPos.ZERO, new GridPos(1, 0, 0), "Out", 0xD97706));
        }

        @Override public List<PortSpec> getPorts() { return ports; }
        @Override public Map<String, WireConnection> getInputConnections() { return conns; }
        @Override public WireValue getCachedInputValue(String inputPortId) { return WireValue.ZERO; }
        @Override public void setCachedInputValue(String inputPortId, WireValue value) {}
        @Override public WireValue getConstantOverride(String inputPortId) { return null; }
        @Override public WireValue getOutputValue(String portId) { return WireValue.ZERO; }
        @Override public boolean evaluate(WireEvaluationContext ctx) { return false; }
    }

    @Test
    void splitPickerThresholdMatchesFourPlusPorts() {
        StubNode threePort = new StubNode(List.of(
                PortSpec.numberInput("A"),
                PortSpec.numberInput("B"),
                PortSpec.numberOutput("Out")
        ));
        StubNode fourPort = new StubNode(List.of(
                PortSpec.numberInput("A"),
                PortSpec.numberInput("B"),
                PortSpec.numberOutput("Out"),
                PortSpec.vectorOutput("Debug").asAdvanced()
        ));
        assertFalse(PortPickerModel.shouldUseSplitPicker(threePort));
        assertTrue(PortPickerModel.shouldUseSplitPicker(fourPort));
        assertFalse(PortPickerModel.shouldUseSplitPicker(null));
    }

    @Test
    void progressiveSimpleVsAdvancedFilteringKeepsWiredAdvancedPortsVisible() {
        StubNode pidLike = new StubNode(List.of(
                PortSpec.numberInput("Setpoint"),
                PortSpec.numberInput("Process"),
                PortSpec.numberInput("Kp", 1.0).asAdvanced(),
                PortSpec.numberInput("Ki", 0.0).asAdvanced(),
                PortSpec.numberOutput("Out"),
                PortSpec.vectorOutput("Debug").asAdvanced()
        ));

        // Simple mode with nothing wired: hides Kp, Ki, Debug (3 hidden advanced ports)
        PortPickerModel simpleIdle = PortPickerModel.build(pidLike, false, null);
        assertEquals(2, simpleIdle.inputs().size());
        assertEquals(1, simpleIdle.outputs().size());
        assertEquals(3, simpleIdle.hiddenAdvancedCount());
        assertFalse(simpleIdle.hasWiredAdvancedPort());
        assertTrue(simpleIdle.inputs().stream().allMatch(PortPickerModel.PortEntry::selectable));
        assertTrue(simpleIdle.outputs().stream().noneMatch(PortPickerModel.PortEntry::selectable));

        // Wire an advanced input (Kp): Simple mode keeps Kp visible and flags hasWiredAdvancedPort!
        pidLike.wire("Kp");
        PortPickerModel simpleWithWiredAdv = PortPickerModel.build(pidLike, false, null);
        assertEquals(3, simpleWithWiredAdv.inputs().size());
        assertEquals(2, simpleWithWiredAdv.hiddenAdvancedCount());
        assertTrue(simpleWithWiredAdv.hasWiredAdvancedPort());
        assertTrue(simpleWithWiredAdv.inputs().stream()
                .anyMatch(e -> e.spec().id().equals("Kp") && e.wired()));

        // Advanced mode exposes every port (0 hidden)
        PortPickerModel adv = PortPickerModel.build(pidLike, true, null);
        assertEquals(4, adv.inputs().size());
        assertEquals(2, adv.outputs().size());
        assertEquals(0, adv.hiddenAdvancedCount());
    }

    @Test
    void draggingWireHighlightsCompatibleOutputsAndDimsIncompatibleOnes() {
        StubNode multiType = new StubNode(List.of(
                PortSpec.numberInput("In"),
                PortSpec.numberOutput("NumOut"),
                PortSpec.stringOutput("StrOut"),
                PortSpec.vectorOutput("VecOut"),
                PortSpec.anyOutput("AnyOut")
        ));

        // Dragging a VECTOR input: only VecOut and AnyOut are compatible & selectable!
        PortPickerModel draggingVec = PortPickerModel.build(multiType, true, PortType.VECTOR);
        assertTrue(draggingVec.draggingWire());
        assertTrue(draggingVec.inputs().stream().noneMatch(PortPickerModel.PortEntry::selectable));

        Map<String, PortPickerModel.PortEntry> byId = new LinkedHashMap<>();
        for (PortPickerModel.PortEntry e : draggingVec.outputs()) {
            byId.put(e.spec().id(), e);
        }
        assertFalse(byId.get("NumOut").compatible());
        assertFalse(byId.get("NumOut").selectable());
        assertFalse(byId.get("StrOut").compatible());
        assertFalse(byId.get("StrOut").selectable());
        assertTrue(byId.get("VecOut").compatible());
        assertTrue(byId.get("VecOut").selectable());
        assertTrue(byId.get("AnyOut").compatible());
        assertTrue(byId.get("AnyOut").selectable());
    }

    @Test
    void wireConnectionWithColorPreservesVisualsAndWaypoints() {
        List<Vec3d> wps = List.of(new Vec3d(0.5, 1.0, 0.5));
        WireConnection original = WireConnection.local(GridPos.ZERO, new GridPos(3, 0, 0), "Out", 0xD97706)
                .withVisuals(true, 2.5f, 0.4f, new Vec3d(0.2, 0.2, 0.2), new Vec3d(0.8, 0.8, 0.8), wps);
        WireConnection dyed = original.withColor(0xFF1D48E0);
        assertEquals(0x1D48E0, dyed.colorRgb());
        assertEquals(original.invisible(), dyed.invisible());
        assertEquals(original.thickness(), dyed.thickness());
        assertEquals(original.sag(), dyed.sag());
        assertEquals(original.receiverAnchor(), dyed.receiverAnchor());
        assertEquals(original.sourceAnchor(), dyed.sourceAnchor());
        assertEquals(original.waypoints(), dyed.waypoints());
    }

    @Test
    void wireRayHitTestDetectsClosestHitAndMisses() {
        List<Vec3d> cable = List.of(
                new Vec3d(0.0, 2.0, 3.0),
                new Vec3d(2.0, 1.7, 3.0),
                new Vec3d(4.0, 2.0, 3.0)
        );
        // Ray straight through midpoint (2.0, 1.7, 3.0) from camera at (2.0, 1.7, 0.0) to (2.0, 1.7, 6.0)
        WireRayHitTest.SegmentHit hit = WireRayHitTest.hitPolyline(
                new Vec3d(2.0, 1.7, 0.0),
                new Vec3d(2.0, 1.7, 6.0),
                cable,
                0.2
        );
        assertNotNull(hit);
        assertEquals(0.0, hit.distSq(), 1e-6);
        assertEquals(0.5, hit.rayT(), 1e-4);

        // Ray passing 0.5 blocks above misses with 0.2 radius
        WireRayHitTest.SegmentHit miss = WireRayHitTest.hitPolyline(
                new Vec3d(2.0, 2.5, 0.0),
                new Vec3d(2.0, 2.5, 6.0),
                cable,
                0.2
        );
        assertNull(miss);
    }
}
