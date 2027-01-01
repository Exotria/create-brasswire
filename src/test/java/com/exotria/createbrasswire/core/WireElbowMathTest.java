package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.WireElbowMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WireElbowMathTest {

    @Test
    void rightAngleCornerGeneratesSmoothCurvedElbow() {
        Vec3d prev = new Vec3d(0, 0, 0);
        Vec3d corner = new Vec3d(1, 0, 0);
        Vec3d next = new Vec3d(1, 1, 0);
        double radius = 0.01275;

        WireElbowMath.ElbowFitting fit = WireElbowMath.computeFitting(prev, corner, next, radius);
        assertNotNull(fit);
        assertFalse(fit.inlineClamp());
        assertEquals(WireElbowMath.ELBOW_CURVE_SEGMENTS + 1, fit.elbowSamples().size());

        // Entry sits on incoming X leg, exit sits on outgoing Y leg
        assertTrue(fit.entry().x() < 1.0 && fit.entry().x() > 0.8);
        assertEquals(0.0, fit.entry().y(), 1e-6);
        assertEquals(1.0, fit.exit().x(), 1e-6);
        assertTrue(fit.exit().y() > 0.0 && fit.exit().y() < 0.2);

        // Midpoint of quadratic Bezier cuts smoothly inside the 90-degree corner
        Vec3d mid = fit.elbowSamples().get(WireElbowMath.ELBOW_CURVE_SEGMENTS / 2);
        assertTrue(mid.x() > fit.entry().x() && mid.x() < 1.0);
        assertTrue(mid.y() > 0.0 && mid.y() < fit.exit().y());
    }

    @Test
    void collinearWaypointProducesInlineClampSleeve() {
        Vec3d prev = new Vec3d(0, 0, 0);
        Vec3d mid = new Vec3d(1, 0, 0);
        Vec3d next = new Vec3d(2.5, 0, 0);

        WireElbowMath.ElbowFitting fit = WireElbowMath.computeFitting(prev, mid, next, 0.013);
        assertNotNull(fit);
        assertTrue(fit.inlineClamp());
        assertEquals(2, fit.elbowSamples().size());
        assertEquals(fit.entry(), fit.elbowSamples().get(0));
        assertEquals(fit.exit(), fit.elbowSamples().get(1));
    }

    @Test
    void shortLegsClampTrimSafelyAndDegenerateReturnsNull() {
        // Very short segment (0.04m) clamps trim to <= 34% so spans never invert
        WireElbowMath.ElbowFitting shortFit = WireElbowMath.computeFitting(
                new Vec3d(0, 0, 0), new Vec3d(0.04, 0, 0), new Vec3d(0.04, 1.0, 0), 0.02);
        assertNotNull(shortFit);
        assertTrue(shortFit.trimDistance() <= 0.04 * 0.35);

        // Zero-length leg safely returns null
        assertNull(WireElbowMath.computeFitting(new Vec3d(1, 2, 3), new Vec3d(1, 2, 3), new Vec3d(2, 2, 3), 0.013));

        // Sizing ratios stay strictly ordered: wireRadius < bodyRadius < collarRadius
        double r = 0.01275;
        assertTrue(WireElbowMath.elbowBodyRadius(r) > r);
        assertTrue(WireElbowMath.collarRadius(r) > WireElbowMath.elbowBodyRadius(r));
    }
}
