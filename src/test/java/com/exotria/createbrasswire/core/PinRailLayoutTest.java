package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface;
import com.exotria.createbrasswire.core.port.PinRailLayout;
import com.exotria.createbrasswire.core.port.PinRailLayout.Edge;
import com.exotria.createbrasswire.core.port.PinRailLayout.PinRailSpec;
import com.exotria.createbrasswire.core.port.PinRailLayout.RoutedPin;
import com.exotria.createbrasswire.core.port.PinRailLayout.TerminalLug;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PinRailLayoutTest {

    @Test
    void discreteLugsRespectCountAndCornerKeepOutZones() {
        List<TerminalLug> fullLugs = PinRailLayout.lugPositions(Surface.WALL_SOUTH, PinRailLayout.FULL_BLOCK_12);
        assertEquals(12, fullLugs.size());

        List<TerminalLug> plateLugs = PinRailLayout.lugPositions(Surface.WALL_SOUTH, PinRailLayout.FACEPLATE_16);
        assertEquals(16, plateLugs.size());

        double keep = PinRailLayout.FACEPLATE_16.cornerKeepOut();
        for (TerminalLug lug : plateLugs) {
            if (lug.edge() == Edge.BOTTOM || lug.edge() == Edge.TOP) {
                assertTrue(lug.u() >= keep && lug.u() <= 1.0 - keep, "Horizontal lug inside corner keep-out: " + lug);
            } else {
                assertTrue(lug.v() >= keep && lug.v() <= 1.0 - keep, "Vertical lug inside corner keep-out: " + lug);
            }
        }
    }

    @Test
    void sameEdgeWiresSortMonotonicallyWithoutCrossing() {
        // 3 wires to the right in scrambled vertical order: top, bottom, middle
        List<Vec3d> dests = List.of(
                new Vec3d(3.0, 0.9, 0.1),
                new Vec3d(3.0, 0.1, 0.1),
                new Vec3d(3.0, 0.5, 0.1)
        );
        List<RoutedPin> pins = PinRailLayout.layoutWires(Surface.WALL_SOUTH, PinRailLayout.FULL_BLOCK_12, dests);
        assertEquals(3, pins.size());
        for (RoutedPin p : pins) {
            assertEquals(Edge.RIGHT, p.assignedEdge());
            assertFalse(p.isSpillover());
            assertFalse(p.isElevatedBus());
            assertTrue(p.exitWaypoints().isEmpty());
        }
        assertTrue(pins.get(0).anchor().y() > pins.get(2).anchor().y());
        assertTrue(pins.get(2).anchor().y() > pins.get(1).anchor().y());
    }

    @Test
    void saturatingAnEdgeSpillsToAdjacentEdgeWithStaggeredWaypoints() {
        // 5 wires all going to the right on FULL_BLOCK_12 (only 3 right-edge lugs)
        List<Vec3d> dests = List.of(
                new Vec3d(3.0, 0.8, 0.1),
                new Vec3d(3.0, 0.6, 0.1),
                new Vec3d(3.0, 0.4, 0.1),
                new Vec3d(3.0, 0.7, 0.1), // spills to TOP edge corner-adjacent lug
                new Vec3d(3.0, 0.9, 0.1)  // spills to TOP edge next lug with staggered exit
        );
        List<RoutedPin> pins = PinRailLayout.layoutWires(Surface.WALL_SOUTH, PinRailLayout.FULL_BLOCK_12, dests);

        int directCount = 0;
        List<RoutedPin> spilled = new ArrayList<>();
        for (RoutedPin p : pins) {
            if (!p.isSpillover()) {
                directCount++;
            } else {
                spilled.add(p);
                assertEquals(Edge.RIGHT, p.preferredEdge());
                assertEquals(Edge.TOP, p.assignedEdge());
                assertEquals(2, p.exitWaypoints().size(), "Spillover lug should emit perpendicular exit + wrap waypoint");
            }
        }
        assertEquals(3, directCount);
        assertEquals(2, spilled.size());
        // Second spilled wire should stagger further outward than the first so wires run parallel
        assertTrue(spilled.get(1).exitWaypoints().get(0).y() > spilled.get(0).exitWaypoints().get(0).y());
    }

    @Test
    void fullPerimeterOverflowStepsUpIntoElevatedBusTier() {
        PinRailSpec spec = PinRailLayout.FULL_BLOCK_12;
        List<Vec3d> dests = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            dests.add(new Vec3d(0.5, -2.0, 0.1));
        }
        List<RoutedPin> pins = PinRailLayout.layoutWires(Surface.WALL_SOUTH, spec, dests);
        assertEquals(14, pins.size());

        long primaryTier = pins.stream().filter(p -> p.busTier() == 0).count();
        long elevatedTier = pins.stream().filter(RoutedPin::isElevatedBus).count();
        assertEquals(12, primaryTier);
        assertEquals(2, elevatedTier);

        for (RoutedPin p : pins) {
            if (p.isElevatedBus()) {
                assertEquals(1, p.busTier());
                assertEquals(spec.depthLow() + spec.busTierStep(), p.anchor().z(), 1e-9);
            }
        }
    }
}
