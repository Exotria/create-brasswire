package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.sensor.RangerGimbalMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link RangerGimbalMath} backing {@code Ranger + Laser 2.0} and
 * {@code Brass Gimbal Aimer}.
 */
class RangerGimbalMathTest {

    @Test
    void shortestArcSlewHandles180WrapCleanly() {
        assertEquals(20.0, RangerGimbalMath.shortestAngleDeltaDeg(170.0, -170.0), 1e-6);
        assertEquals(-20.0, RangerGimbalMath.shortestAngleDeltaDeg(-170.0, 170.0), 1e-6);

        double stepped = RangerGimbalMath.slewAngleDeg(175.0, -175.0, 12.0);
        assertEquals(-175.0, stepped, 1e-6);
    }

    @Test
    void gimbalOffsetAllowsPeekOutOpenFaceOnly() {
        Vec3d clampedUp = RangerGimbalMath.clampGimbalOffset(new Vec3d(2.0, 2.0, -2.0), new Vec3d(0, 1, 0));
        assertEquals(0.45, clampedUp.x(), 1e-6);
        assertEquals(0.95, clampedUp.y(), 1e-6);
        assertEquals(-0.45, clampedUp.z(), 1e-6);

        Vec3d clampedDown = RangerGimbalMath.clampGimbalOffset(new Vec3d(0.0, -2.0, 0.0), new Vec3d(0, -1, 0));
        assertEquals(-0.95, clampedDown.y(), 1e-6);
    }

    @Test
    void mountAnglesProduceExactCardinalAimVectors() {
        Vec3d fwd = new Vec3d(0, 0, -1);   // North
        Vec3d right = new Vec3d(1, 0, 0);  // East
        Vec3d up = new Vec3d(0, 1, 0);     // Up

        Vec3d straight = RangerGimbalMath.aimDirectionFromMountAngles(fwd, right, up, 0.0, 0.0);
        assertEquals(0.0, straight.x(), 1e-6);
        assertEquals(0.0, straight.y(), 1e-6);
        assertEquals(-1.0, straight.z(), 1e-6);

        Vec3d east = RangerGimbalMath.aimDirectionFromMountAngles(fwd, right, up, 0.0, 90.0);
        assertEquals(1.0, east.x(), 1e-6);
        assertEquals(0.0, east.z(), 1e-6);

        Vec3d straightUp = RangerGimbalMath.aimDirectionFromMountAngles(fwd, right, up, 90.0, 45.0);
        assertEquals(1.0, straightUp.y(), 1e-6);
    }
}
