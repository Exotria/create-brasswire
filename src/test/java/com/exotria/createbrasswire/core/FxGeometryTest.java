package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.fx.FxGeometry;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for {@link FxGeometry} Trail ribbon buffering and Tesla Arc generation.
 */
class FxGeometryTest {

    @Test
    void trailBufferRespectsMinStepCapAndLifetimePruning() {
        FxGeometry.TrailBuffer buf = new FxGeometry.TrailBuffer();
        buf.record(new Vec3d(0, 0, 0), 1000L, 0.1);
        // Too close -> ignored
        buf.record(new Vec3d(0.02, 0, 0), 1050L, 0.1);
        assertEquals(1, buf.size());

        // Far enough -> recorded
        buf.record(new Vec3d(0.5, 0, 0), 1100L, 0.1);
        buf.record(new Vec3d(1.0, 0, 0), 1500L, 0.1);
        assertEquals(3, buf.size());

        // Prune with 0.5s lifetime at t=1700ms -> 1000ms and 1100ms samples expire, 1500ms stays
        buf.prune(1700L, 0.5);
        assertEquals(1, buf.size());
        assertEquals(new Vec3d(1.0, 0, 0), buf.snapshot().get(0).pos());

        // Capacity bound
        for (int i = 0; i < 120; i++) {
            buf.record(new Vec3d(i * 1.0, 0, 0), 2000L + i * 10L, 0.05);
        }
        assertEquals(FxGeometry.MAX_TRAIL_POINTS, buf.size());
    }

    @Test
    void teslaArcAnchorsEndpointsAndCracklesInMiddle() {
        Vec3d start = new Vec3d(1, 2, 3);
        Vec3d end = new Vec3d(7, 2, 3);
        List<Vec3d> pts = FxGeometry.generateTeslaArc(start, end, 1.5, 42L);

        assertTrue(pts.size() >= 5, "6-block arc should have multiple segments");
        assertEquals(start, pts.get(0), "Arc start must be exact");
        assertEquals(end, pts.get(pts.size() - 1), "Arc end must be exact");

        // Verify deterministic reproduction for same seed and variation for next seed
        assertEquals(pts, FxGeometry.generateTeslaArc(start, end, 1.5, 42L));
        assertNotEquals(pts, FxGeometry.generateTeslaArc(start, end, 1.5, 43L));

        // At least one interior point should deflect laterally off the y=2, z=3 line
        boolean deflected = false;
        for (int i = 1; i < pts.size() - 1; i++) {
            Vec3d p = pts.get(i);
            if (Math.abs(p.y() - 2.0) > 1e-3 || Math.abs(p.z() - 3.0) > 1e-3) {
                deflected = true;
                break;
            }
        }
        assertTrue(deflected, "Tesla arc interior should deflect laterally");
    }

    @Test
    void teslaArcHandlesVerticalAndDegenerateSpansSafely() {
        Vec3d a = new Vec3d(0, 0, 0);
        Vec3d b = new Vec3d(0, 10, 0);
        List<Vec3d> vertical = FxGeometry.generateTeslaArc(a, b, 2.5, 99L);
        assertEquals(a, vertical.get(0));
        assertEquals(b, vertical.get(vertical.size() - 1));
        for (Vec3d p : vertical) {
            assertTrue(Double.isFinite(p.x()) && Double.isFinite(p.y()) && Double.isFinite(p.z()));
        }

        List<Vec3d> zero = FxGeometry.generateTeslaArc(a, a, 1.0, 1L);
        assertEquals(2, zero.size());

        assertEquals(1, FxGeometry.boltCountForIntensity(0.8));
        assertEquals(2, FxGeometry.boltCountForIntensity(1.6));
        assertEquals(3, FxGeometry.boltCountForIntensity(2.5));
    }
}
