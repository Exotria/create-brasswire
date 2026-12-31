package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.NodeEdgeAnchor;
import com.exotria.createbrasswire.core.port.NodeEdgeAnchor.PerimeterBox;
import com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NodeEdgeAnchorTest {

    private static final double EPS = 1e-9;

    @Test
    void chipSlotBoxesMatch3x3GridAndConnectCleanlyAcrossChipEdges() {
        // Center slot 4 spans [6/16..10/16] x [6/16..10/16] at depth 1/16 on WALL_SOUTH
        PerimeterBox slot4 = NodeEdgeAnchor.chipSlotBox(4);
        Vec3d toRight = NodeEdgeAnchor.closestEdgeAnchor(Surface.WALL_SOUTH, slot4, new Vec3d(2.5, 0.5, 0.14));
        assertEquals(10.0 / 16.0, toRight.x(), EPS);
        assertEquals(8.0 / 16.0, toRight.y(), EPS);
        assertEquals(1.0 / 16.0, toRight.z(), EPS);

        // Adjacent same-block jumper: slot 4 ([6..10]x[6..10]) to slot 1 ([6..10]x[1..5]) directly below
        Vec3d slot4Bottom = NodeEdgeAnchor.closestEdgeAnchor(Surface.WALL_SOUTH, slot4, new Vec3d(8.0 / 16.0, 3.0 / 16.0, 1.0 / 16.0));
        Vec3d slot1Top = NodeEdgeAnchor.closestEdgeAnchor(Surface.WALL_SOUTH, NodeEdgeAnchor.chipSlotBox(1), slot4Bottom);
        assertEquals(8.0 / 16.0, slot4Bottom.x(), EPS);
        assertEquals(6.0 / 16.0, slot4Bottom.y(), EPS);
        assertEquals(8.0 / 16.0, slot1Top.x(), EPS);
        assertEquals(5.0 / 16.0, slot1Top.y(), EPS);
    }

    @Test
    void multipleConnectionsOnChipFanOutWithoutCrowdingAcrossAll16Spots() {
        PerimeterBox slot4 = NodeEdgeAnchor.chipSlotBox(4);
        Vec3d destBelow = new Vec3d(8.0 / 16.0, -1.0, 1.0 / 16.0);

        List<Vec3d> occupied = new ArrayList<>();
        // First 5 wires all coming from straight below should fan cleanly across the bottom edge:
        // center (8/16), +1px (9/16), -1px (7/16), corners (10/16) and (6/16)
        for (int i = 0; i < 5; i++) {
            Vec3d next = NodeEdgeAnchor.closestEdgeAnchor(Surface.WALL_SOUTH, slot4, destBelow, occupied);
            assertEquals(6.0 / 16.0, next.y(), EPS, "First 5 wires from below should sit on bottom edge");
            for (Vec3d prev : occupied) {
                double dist = Math.hypot(next.x() - prev.x(), next.y() - prev.y());
                assertTrue(dist >= (0.68 / 16.0) - 1e-6, "Wire " + i + " crowded an existing anchor: dist=" + dist);
            }
            occupied.add(next);
        }
        assertEquals(8.0 / 16.0, occupied.get(0).x(), EPS);
        assertEquals(9.0 / 16.0, occupied.get(1).x(), EPS);
        assertEquals(7.0 / 16.0, occupied.get(2).x(), EPS);
        assertEquals(10.0 / 16.0, occupied.get(3).x(), EPS);
        assertEquals(6.0 / 16.0, occupied.get(4).x(), EPS);

        // Next 11 wires should fill all remaining 11 distinct spots around the 16px perimeter with zero overlap
        for (int i = 5; i < 16; i++) {
            Vec3d next = NodeEdgeAnchor.closestEdgeAnchor(Surface.WALL_SOUTH, slot4, destBelow, occupied);
            for (Vec3d prev : occupied) {
                double dist = Math.hypot(next.x() - prev.x(), next.y() - prev.y());
                assertTrue(dist >= (0.68 / 16.0) - 1e-6, "Wire " + i + " overlapped before all 16 spots filled: dist=" + dist);
            }
            occupied.add(next);
        }

        // 17th wire (after all 16 spots have crowd=1) should return to the closest spot (crowd=1 -> 2)
        Vec3d overflow = NodeEdgeAnchor.closestEdgeAnchor(Surface.WALL_SOUTH, slot4, destBelow, occupied);
        assertEquals(8.0 / 16.0, overflow.x(), EPS);
        assertEquals(6.0 / 16.0, overflow.y(), EPS);
    }

    @Test
    void multipleScreenConnectionsFanOutAlongBezelWithoutCrowding() {
        Vec3d sensorBelow = new Vec3d(0.5, -0.5, 0.14);
        List<Vec3d> occupied = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Vec3d next = NodeEdgeAnchor.closestEdgeAnchor(Surface.WALL_SOUTH, NodeEdgeAnchor.WIRE_SCREEN_BOX, sensorBelow, occupied);
            assertEquals(NodeEdgeAnchor.WIRE_SCREEN_BOX.vMin(), next.y(), EPS);
            for (Vec3d prev : occupied) {
                assertTrue(Math.abs(next.x() - prev.x()) >= (1.0 / 16.0),
                        "Screen bezel wires should stay cleanly separated");
            }
            occupied.add(next);
        }
    }

    @Test
    void tieBreakerAvoidsCrossingExistingWireWhenSlightlyOffset() {
        PerimeterBox slot4 = NodeEdgeAnchor.chipSlotBox(4);
        // Existing wire occupies right edge center (10/16, 8/16)
        List<Vec3d> existing = List.of(new Vec3d(10.0 / 16.0, 8.0 / 16.0, 1.0 / 16.0));

        // Second wire comes from right and slightly BELOW (y = 7.8/16): should step DOWN to 6.8/16, not cross over to 8.8/16
        Vec3d belowRight = NodeEdgeAnchor.closestEdgeAnchor(
                Surface.WALL_SOUTH, slot4, new Vec3d(2.5, 7.8 / 16.0, 1.0 / 16.0), existing);
        assertEquals(10.0 / 16.0, belowRight.x(), EPS);
        assertTrue(belowRight.y() < 8.0 / 16.0, "Expected anchor below existing wire to avoid crossing, got y=" + belowRight.y());

        // Second wire comes from right and slightly ABOVE (y = 8.2/16): should step UP to 9.2/16
        Vec3d aboveRight = NodeEdgeAnchor.closestEdgeAnchor(
                Surface.WALL_SOUTH, slot4, new Vec3d(2.5, 8.2 / 16.0, 1.0 / 16.0), existing);
        assertEquals(10.0 / 16.0, aboveRight.x(), EPS);
        assertTrue(aboveRight.y() > 8.0 / 16.0, "Expected anchor above existing wire to avoid crossing, got y=" + aboveRight.y());
    }

    @Test
    void multiWireBusBetweenTwoChipsLaysOutParallelWithoutCrossing() {
        // Two WALL_SOUTH chips at (0,0,0) slot 4 and (2,0,0) slot 4
        PerimeterBox slot4 = NodeEdgeAnchor.chipSlotBox(4);
        List<Vec3d> recvExisting = new ArrayList<>();
        List<Vec3d> srcExisting = new ArrayList<>();

        for (int i = 0; i < 3; i++) {
            // Receiver at (2,0,0) looks toward source center at (-2 + 0.5, 0.5, 0.0625)
            Vec3d recvAnchor = NodeEdgeAnchor.closestEdgeAnchor(
                    Surface.WALL_SOUTH, slot4, new Vec3d(-1.5, 0.5, 1.0 / 16.0), recvExisting);
            // Source at (0,0,0) looks toward receiver's newly chosen anchor at (+2 + recvAnchor.x, recvAnchor.y, recvAnchor.z)
            Vec3d srcAnchor = NodeEdgeAnchor.closestEdgeAnchor(
                    Surface.WALL_SOUTH, slot4,
                    new Vec3d(2.0 + recvAnchor.x(), recvAnchor.y(), recvAnchor.z()), srcExisting);

            // Both endpoints should match exact Y so all 3 wires run perfectly parallel!
            assertEquals(recvAnchor.y(), srcAnchor.y(), EPS, "Bus wire " + i + " should stay horizontal/parallel");
            assertEquals(6.0 / 16.0, recvAnchor.x(), EPS);
            assertEquals(10.0 / 16.0, srcAnchor.x(), EPS);

            recvExisting.add(recvAnchor);
            srcExisting.add(srcAnchor);
        }
    }

    @Test
    void chipEdgeAnchorIsEquivariantUnderQuarterTurnRotation() {
        PerimeterBox slot4 = NodeEdgeAnchor.chipSlotBox(4);
        Vec3d destSouth = new Vec3d(2.5, 0.3, 1.0 / 16.0);
        Vec3d anchorSouth = NodeEdgeAnchor.closestEdgeAnchor(Surface.WALL_SOUTH, slot4, destSouth);

        Vec3d rotatedAnchor = rotateAroundCenter(anchorSouth, 1);
        Vec3d rotatedDest = rotateAroundCenter(destSouth, 1);
        Vec3d anchorWest = NodeEdgeAnchor.closestEdgeAnchor(Surface.WALL_WEST, slot4, rotatedDest);

        assertEquals(anchorWest.x(), rotatedAnchor.x(), EPS);
        assertEquals(anchorWest.y(), rotatedAnchor.y(), EPS);
        assertEquals(anchorWest.z(), rotatedAnchor.z(), EPS);
    }

    @Test
    void angularPinResortingEliminatesCrossingsRegardlessOfConnectOrder() {
        PerimeterBox slot4 = NodeEdgeAnchor.chipSlotBox(4);
        // Connect in deliberately scrambled order across the right edge (crossing the 0/360 angle seam!):
        // Wire 0 -> top-right (+2, +0.9), Wire 1 -> bottom-right (+2, +0.1), Wire 2 -> straight-right (+2, +0.5)
        List<Vec3d> dests = List.of(
                new Vec3d(2.0, 0.9, 1.0 / 16.0),
                new Vec3d(2.0, 0.1, 1.0 / 16.0),
                new Vec3d(2.0, 0.5, 1.0 / 16.0)
        );
        List<Vec3d> anchors = NodeEdgeAnchor.sortAnchorsAngularly(Surface.WALL_SOUTH, slot4, dests);
        assertEquals(3, anchors.size());

        // Anchors must match destination Y ordering monotonically (top > mid > bottom) — zero "X" crossing!
        assertTrue(anchors.get(0).y() > anchors.get(2).y(), "Top wire should take upper pin");
        assertTrue(anchors.get(2).y() > anchors.get(1).y(), "Mid wire should sit above bottom wire");
    }

    @Test
    void cornerKeepOutPreventsAnchorsFromClippingCornerBevels() {
        double keepOut = 2.5 / 16.0;
        PerimeterBox beveled = NodeEdgeAnchor.WIRE_SCREEN_BOX.withCornerKeepOut(keepOut);

        // Aim directly at top-right corner (2.0, 2.0) — must snap cleanly out of the corner keep-out zone
        Vec3d cornerAim = NodeEdgeAnchor.closestEdgeAnchor(
                Surface.WALL_SOUTH, beveled, new Vec3d(2.0, 2.0, 1.5 / 16.0));
        boolean nearU = (cornerAim.x() - beveled.uMin() < keepOut - 1e-6)
                || (beveled.uMax() - cornerAim.x() < keepOut - 1e-6);
        boolean nearV = (cornerAim.y() - beveled.vMin() < keepOut - 1e-6)
                || (beveled.vMax() - cornerAim.y() < keepOut - 1e-6);
        assertTrue(!(nearU && nearV), "Anchor violated corner keep-out dead zone: " + cornerAim);
    }

    private static Vec3d rotateAroundCenter(Vec3d p, int quarterTurnsCW) {
        Vec3d c = new Vec3d(p.x() - 0.5, p.y() - 0.5, p.z() - 0.5);
        Vec3d r = OffsetTransformUtil.rotateVecY(c, quarterTurnsCW);
        return new Vec3d(r.x() + 0.5, r.y() + 0.5, r.z() + 0.5);
    }
}
