package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.screen.WireScreenBezel;
import com.exotria.createbrasswire.core.screen.WireScreenBezel.Surface;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WireScreenBezelTest {

    private static final double EPS = 1e-9;

    @Test
    void straightDropsAlignCleanlyToBottomTopLeftRightBezels() {
        // Wall screen facing SOUTH sits at z = DEPTH_LOW, surface axes are (x, y).
        // 3x3 chip columns directly below (y = -0.5) at x = 3/16, 8/16, 13/16
        double[] cols = {3.0 / 16.0, 8.0 / 16.0, 13.0 / 16.0};
        for (double cx : cols) {
            Vec3d anchor = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, new Vec3d(cx, -0.5, 0.14));
            assertEquals(cx, anchor.x(), EPS);
            assertEquals(WireScreenBezel.BEZEL_MIN, anchor.y(), EPS);
            assertEquals(WireScreenBezel.DEPTH_LOW, anchor.z(), EPS);
        }

        // Directly above -> top bezel aligned to destination X
        Vec3d above = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, new Vec3d(0.75, 2.2, 0.14));
        assertEquals(0.75, above.x(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MAX, above.y(), EPS);
        assertEquals(WireScreenBezel.DEPTH_LOW, above.z(), EPS);

        // Directly right -> right bezel aligned to destination Y
        Vec3d right = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, new Vec3d(3.5, 0.25, 0.14));
        assertEquals(WireScreenBezel.BEZEL_MAX, right.x(), EPS);
        assertEquals(0.25, right.y(), EPS);
        assertEquals(WireScreenBezel.DEPTH_LOW, right.z(), EPS);

        // Directly left -> left bezel aligned to destination Y
        Vec3d left = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, new Vec3d(-2.0, 0.8, 0.14));
        assertEquals(WireScreenBezel.BEZEL_MIN, left.x(), EPS);
        assertEquals(0.8, left.y(), EPS);
        assertEquals(WireScreenBezel.DEPTH_LOW, left.z(), EPS);
    }

    @Test
    void diagonalDestinationsSnapToNearestBezelCorner() {
        // Down-right diagonal -> bottom-right corner
        Vec3d br = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, new Vec3d(2.5, -1.2, 0.14));
        assertEquals(WireScreenBezel.BEZEL_MAX, br.x(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MIN, br.y(), EPS);
        assertEquals(WireScreenBezel.DEPTH_LOW, br.z(), EPS);

        // Up-left diagonal -> top-left corner
        Vec3d tl = WireScreenBezel.closestBezelAnchor(Surface.WALL_NORTH, new Vec3d(-1.5, 2.5, 0.86));
        assertEquals(WireScreenBezel.BEZEL_MIN, tl.x(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MAX, tl.y(), EPS);
        assertEquals(WireScreenBezel.DEPTH_HIGH, tl.z(), EPS);
    }

    @Test
    void interiorProjectionsSnapOutToNearestBezelEdgeAndNeverLandOnGlass() {
        // Slightly left of center directly in front of the screen -> left bezel
        Vec3d nearLeft = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, new Vec3d(0.25, 0.5, 3.0));
        assertEquals(WireScreenBezel.BEZEL_MIN, nearLeft.x(), EPS);
        assertEquals(0.5, nearLeft.y(), EPS);

        // Slightly right of center -> right bezel
        Vec3d nearRight = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, new Vec3d(0.8, 0.5, 3.0));
        assertEquals(WireScreenBezel.BEZEL_MAX, nearRight.x(), EPS);
        assertEquals(0.5, nearRight.y(), EPS);

        // Slightly above center -> top bezel
        Vec3d nearTop = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, new Vec3d(0.5, 0.75, 3.0));
        assertEquals(0.5, nearTop.x(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MAX, nearTop.y(), EPS);

        // Exact dead-center tie breaks cleanly to bottom bezel on wall screens
        Vec3d deadCenter = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, new Vec3d(0.5, 0.5, 3.0));
        assertEquals(0.5, deadCenter.x(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MIN, deadCenter.y(), EPS);
        assertEquals(WireScreenBezel.DEPTH_LOW, deadCenter.z(), EPS);
    }

    @Test
    void allSixOrientationsUseExpectedPanelDepthAndAxes() {
        Vec3d floor = WireScreenBezel.closestBezelAnchor(Surface.FLOOR, new Vec3d(2.0, 0.5, 0.3));
        assertEquals(WireScreenBezel.BEZEL_MAX, floor.x(), EPS);
        assertEquals(WireScreenBezel.DEPTH_LOW, floor.y(), EPS);
        assertEquals(0.3, floor.z(), EPS);

        Vec3d ceiling = WireScreenBezel.closestBezelAnchor(Surface.CEILING, new Vec3d(0.4, 0.5, -1.5));
        assertEquals(0.4, ceiling.x(), EPS);
        assertEquals(WireScreenBezel.DEPTH_HIGH, ceiling.y(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MIN, ceiling.z(), EPS);

        Vec3d wallEast = WireScreenBezel.closestBezelAnchor(Surface.WALL_EAST, new Vec3d(1.0, 0.7, 2.5));
        assertEquals(WireScreenBezel.DEPTH_LOW, wallEast.x(), EPS);
        assertEquals(0.7, wallEast.y(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MAX, wallEast.z(), EPS);

        Vec3d wallWest = WireScreenBezel.closestBezelAnchor(Surface.WALL_WEST, new Vec3d(-1.0, -0.5, 0.6));
        assertEquals(WireScreenBezel.DEPTH_HIGH, wallWest.x(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MIN, wallWest.y(), EPS);
        assertEquals(0.6, wallWest.z(), EPS);
    }

    @Test
    void bezelAnchorIsEquivariantUnderQuarterTurnRotations() {
        // WALL_SOUTH rotated 90 deg CW around Y becomes WALL_WEST
        Vec3d destSouth = new Vec3d(2.5, 0.3, 0.14);
        Vec3d anchorSouth = WireScreenBezel.closestBezelAnchor(Surface.WALL_SOUTH, destSouth);

        Vec3d rotatedAnchor = rotateAroundCenter(anchorSouth, 1);
        Vec3d rotatedDest = rotateAroundCenter(destSouth, 1);
        Vec3d anchorWest = WireScreenBezel.closestBezelAnchor(Surface.WALL_WEST, rotatedDest);

        assertEquals(anchorWest.x(), rotatedAnchor.x(), EPS);
        assertEquals(anchorWest.y(), rotatedAnchor.y(), EPS);
        assertEquals(anchorWest.z(), rotatedAnchor.z(), EPS);
    }

    @Test
    void nonFiniteAndNullInputsFallbackSafelyOntoBezel() {
        Vec3d nanAnchor = WireScreenBezel.closestBezelAnchor(Surface.WALL_EAST, new Vec3d(Double.NaN, Double.POSITIVE_INFINITY, 0.5));
        assertTrue(Double.isFinite(nanAnchor.x()));
        assertTrue(Double.isFinite(nanAnchor.y()));
        assertTrue(Double.isFinite(nanAnchor.z()));
        assertEquals(WireScreenBezel.DEPTH_LOW, nanAnchor.x(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MIN, nanAnchor.y(), EPS);

        Vec3d nullTarget = WireScreenBezel.closestBezelAnchor(Surface.FLOOR, null);
        assertEquals(WireScreenBezel.DEPTH_LOW, nullTarget.y(), EPS);
        assertEquals(WireScreenBezel.BEZEL_MIN, nullTarget.z(), EPS);
    }

    private static Vec3d rotateAroundCenter(Vec3d p, int quarterTurnsCW) {
        Vec3d c = new Vec3d(p.x() - 0.5, p.y() - 0.5, p.z() - 0.5);
        Vec3d r = OffsetTransformUtil.rotateVecY(c, quarterTurnsCW);
        return new Vec3d(r.x() + 0.5, r.y() + 0.5, r.z() + 0.5);
    }
}
