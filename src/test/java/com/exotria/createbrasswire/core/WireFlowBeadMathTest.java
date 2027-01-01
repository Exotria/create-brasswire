package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.WireFlowBeadMath;
import com.exotria.createbrasswire.core.port.WireFlowBeadMath.FlowBead;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WireFlowBeadMathTest {

    @Test
    void beadsTravelStrictlyFromSourceTowardReceiver() {
        List<Vec3d> recvToSrc = List.of(new Vec3d(0.0, 0.0, 0.0), new Vec3d(0.0, 0.0, 2.0));
        List<Vec3d> flowPath = WireFlowBeadMath.sampleFlowPath(recvToSrc, 0.0f, 16.0, false, 0.01275);
        assertTrue(flowPath.size() >= 2);
        assertEquals(2.0, flowPath.get(0).z(), 1e-6);
        assertEquals(0.0, flowPath.get(flowPath.size() - 1).z(), 1e-6);

        List<FlowBead> early = WireFlowBeadMath.computeBeads(flowPath, 100L);
        List<FlowBead> later = WireFlowBeadMath.computeBeads(flowPath, 250L);
        assertFalse(early.isEmpty());
        assertFalse(later.isEmpty());

        double earlyFirstZ = midZ(early.get(0));
        double laterFirstZ = midZ(later.get(0));
        // On a Source (z=2.0) -> Receiver (z=0.0) path, increasing time moves beads toward z=0.0
        assertTrue(laterFirstZ < earlyFirstZ,
                "Expected bead midpoint Z to decrease toward receiver: early=" + earlyFirstZ + " later=" + laterFirstZ);
    }

    @Test
    void shortMicroJumperAndLongSpanBothProduceCrispSeamlessBeads() {
        List<Vec3d> jumper = WireFlowBeadMath.sampleFlowPath(
                List.of(new Vec3d(0.0, 0.0, 0.0), new Vec3d(0.20, 0.0, 0.0)),
                0.0f, 9.0, false, 0.01275);
        assertFalse(WireFlowBeadMath.computeBeads(jumper, 0L).isEmpty());
        assertFalse(WireFlowBeadMath.computeBeads(jumper, 360L).isEmpty());

        List<Vec3d> longCable = WireFlowBeadMath.sampleFlowPath(
                List.of(new Vec3d(0.0, 0.0, 0.0), new Vec3d(10.0, 0.0, 0.0)),
                0.65f, 100.0, false, 0.01275);
        List<FlowBead> t0 = WireFlowBeadMath.computeBeads(longCable, 0L);
        List<FlowBead> tWrap = WireFlowBeadMath.computeBeads(longCable, WireFlowBeadMath.CYCLE_PERIOD_MS);
        assertFalse(t0.isEmpty());
        assertEquals(t0, tWrap, "Bead positions must wrap seamlessly at CYCLE_PERIOD_MS");
    }

    @Test
    void routedWaypointCableSlicesSmoothlyAcrossBrassElbow() {
        List<Vec3d> recvToSrc = List.of(
                new Vec3d(0.0, 0.0, 0.0),
                new Vec3d(1.0, 0.0, 0.0),
                new Vec3d(1.0, 0.0, 1.0)
        );
        List<Vec3d> flowPath = WireFlowBeadMath.sampleFlowPath(recvToSrc, 0.0f, 25.0, false, 0.01275);
        assertTrue(flowPath.size() >= 5, "Expected sampled segments plus brass elbow curve points");
        assertEquals(1.0, flowPath.get(0).x(), 1e-6);
        assertEquals(1.0, flowPath.get(0).z(), 1e-6);
        assertEquals(0.0, flowPath.get(flowPath.size() - 1).x(), 1e-6);
        assertEquals(0.0, flowPath.get(flowPath.size() - 1).z(), 1e-6);

        List<FlowBead> beads = WireFlowBeadMath.computeBeads(flowPath, 300L);
        assertFalse(beads.isEmpty());
        for (FlowBead b : beads) {
            assertFalse(b.core().isEmpty());
            assertFalse(b.casing().isEmpty());
        }
    }

    @Test
    void pureBrightnessHighlightPreservesHueLiftsBlackAndFramesWhite() {
        int crimsonHi = WireFlowBeadMath.computeBeadHighlightRgb(0xE11D48);
        assertTrue(((crimsonHi >> 16) & 0xFF) > ((crimsonHi >> 8) & 0xFF));
        assertTrue(((crimsonHi >> 16) & 0xFF) > (crimsonHi & 0xFF));

        int cyanHi = WireFlowBeadMath.computeBeadHighlightRgb(0x38BDF8);
        assertTrue((cyanHi & 0xFF) > ((cyanHi >> 16) & 0xFF));

        int blackHi = WireFlowBeadMath.computeBeadHighlightRgb(0x111111);
        assertTrue(((blackHi >> 16) & 0xFF) > 0x90,
                "Near-black wires should lift into crisp silver: 0x" + Integer.toHexString(blackHi));

        int whiteCasing = WireFlowBeadMath.computeBeadCasingRgb(0xF1F5F9);
        assertTrue(((whiteCasing >> 16) & 0xFF) < 0xB0);
        assertTrue(((whiteCasing >> 8) & 0xFF) < 0xB0);
        assertTrue((whiteCasing & 0xFF) < 0xB0);
    }

    private static double midZ(FlowBead bead) {
        var first = bead.core().get(0);
        var last = bead.core().get(bead.core().size() - 1);
        return (first.start().z() + last.end().z()) * 0.5;
    }
}
