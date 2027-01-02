package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrientationMathTest {

    private static final double TOL = 1e-4;

    @Test
    void identityQuaternionProducesZeroAngles() {
        OrientationMath.EulerAngles a = OrientationMath.fromQuaternion(0, 0, 0, 1);
        assertEquals(0.0, a.pitchDeg(), TOL);
        assertEquals(0.0, a.yawDeg(), TOL);
        assertEquals(0.0, a.rollDeg(), TOL);
        assertEquals(0.0, a.headingDeg(), TOL);
    }

    @Test
    void pureAxisRotationsExtractExactEulerAngles() {
        // Pure Pitch +30 deg around +X
        double pHalf = Math.toRadians(30.0) / 2.0;
        OrientationMath.EulerAngles pitch = OrientationMath.fromQuaternion(Math.sin(pHalf), 0, 0, Math.cos(pHalf));
        assertEquals(30.0, pitch.pitchDeg(), TOL);
        assertEquals(0.0, pitch.yawDeg(), TOL);
        assertEquals(0.0, pitch.rollDeg(), TOL);

        // Pure Yaw -45 deg around +Y -> heading 315 deg
        double yHalf = Math.toRadians(-45.0) / 2.0;
        OrientationMath.EulerAngles yaw = OrientationMath.fromQuaternion(0, Math.sin(yHalf), 0, Math.cos(yHalf));
        assertEquals(0.0, yaw.pitchDeg(), TOL);
        assertEquals(-45.0, yaw.yawDeg(), TOL);
        assertEquals(0.0, yaw.rollDeg(), TOL);
        assertEquals(315.0, yaw.headingDeg(), TOL);

        // Pure Roll +60 deg around +Z
        double rHalf = Math.toRadians(60.0) / 2.0;
        OrientationMath.EulerAngles roll = OrientationMath.fromQuaternion(0, 0, Math.sin(rHalf), Math.cos(rHalf));
        assertEquals(0.0, roll.pitchDeg(), TOL);
        assertEquals(0.0, roll.yawDeg(), TOL);
        assertEquals(60.0, roll.rollDeg(), TOL);
    }

    @Test
    void gimbalLockAtNinetyDegreesPitchRemainsFiniteAndClean() {
        double half = Math.toRadians(90.0) / 2.0;
        OrientationMath.EulerAngles straightUp = OrientationMath.fromQuaternion(Math.sin(half), 0, 0, Math.cos(half));
        assertEquals(90.0, straightUp.pitchDeg(), TOL);
        assertEquals(0.0, straightUp.rollDeg(), TOL);
        assertTrue(Double.isFinite(straightUp.yawDeg()));
        assertTrue(straightUp.headingDeg() >= 0.0 && straightUp.headingDeg() < 360.0);

        OrientationMath.EulerAngles straightDown = OrientationMath.fromQuaternion(-Math.sin(half), 0, 0, Math.cos(half));
        assertEquals(-90.0, straightDown.pitchDeg(), TOL);
        assertEquals(0.0, straightDown.rollDeg(), TOL);
    }

    @Test
    void fromBasisMatchesNinetyDegreeYawRotation() {
        // Rotating +90 deg around +Y: right=(0,0,-1), up=(0,1,0), forward=(1,0,0)
        OrientationMath.EulerAngles a = OrientationMath.fromBasis(
                new Vec3d(0, 0, -1),
                new Vec3d(0, 1, 0),
                new Vec3d(1, 0, 0)
        );
        assertEquals(0.0, a.pitchDeg(), TOL);
        assertEquals(90.0, a.yawDeg(), TOL);
        assertEquals(0.0, a.rollDeg(), TOL);
        assertEquals(90.0, a.headingDeg(), TOL);
    }

    @Test
    void angularVelocityExtractsDegPerSecondFromConsecutiveQuaternions() {
        // 4.5 deg around +Y in 1 tick = 90 deg/sec around +Y
        double half = Math.toRadians(4.5) / 2.0;
        Vec3d omega = OrientationMath.angularVelocityDegPerSec(
                0, 0, 0, 1,
                0, Math.sin(half), 0, Math.cos(half),
                1.0
        );
        assertEquals(0.0, omega.x(), 1e-3);
        assertEquals(90.0, omega.y(), 1e-3);
        assertEquals(0.0, omega.z(), 1e-3);
    }

    @Test
    void nonFiniteAndZeroInputsAreSanitized() {
        OrientationMath.EulerAngles nan = OrientationMath.fromQuaternion(Double.NaN, 0, 0, 1);
        assertEquals(OrientationMath.EulerAngles.ZERO, nan);

        OrientationMath.EulerAngles zero = OrientationMath.fromQuaternion(0, 0, 0, 0);
        assertEquals(OrientationMath.EulerAngles.ZERO, zero);

        assertEquals(0.0, OrientationMath.normalizeHeading(360.0), TOL);
        assertEquals(270.0, OrientationMath.normalizeHeading(-90.0), TOL);
        assertEquals(0.0, OrientationMath.normalizeHeading(Double.POSITIVE_INFINITY), TOL);
    }

    @Test
    void bodyAngularVelocityAndLocalVelocityAvoidEulerWrapSpikes() {
        // Ship yawed +90 deg (facing +X in world) moving along +X at 10 m/s -> local Forward (+Z) = +10
        OrientationMath.Quat yaw90 = OrientationMath.fromEuler(0.0, 90.0, 0.0);
        Vec3d localVel = OrientationMath.worldVectorToLocal(yaw90.x(), yaw90.y(), yaw90.z(), yaw90.w(), new Vec3d(10.0, 2.0, 0.0));
        assertEquals(0.0, localVel.x(), 1e-3);
        assertEquals(2.0, localVel.y(), 1e-3);
        assertEquals(10.0, localVel.z(), 1e-3);

        // Body-frame pitch rate of +4 deg/tick = +80 deg/sec while yawed across ±180 deg boundary
        OrientationMath.Quat prev = OrientationMath.fromEuler(0.0, 179.0, 0.0);
        OrientationMath.Quat pitchStep = OrientationMath.fromEuler(4.0, 0.0, 0.0);
        OrientationMath.Quat curr = prev.multiply(pitchStep);
        Vec3d bodyOmega = OrientationMath.bodyAngularVelocityDegPerSec(
                prev.x(), prev.y(), prev.z(), prev.w(),
                curr.x(), curr.y(), curr.z(), curr.w(),
                1.0
        );
        assertEquals(80.0, bodyOmega.x(), 1e-2, "Body-frame pitch rate must stay +80 deg/s regardless of yaw");
        assertEquals(0.0, bodyOmega.y(), 1e-2);
        assertEquals(0.0, bodyOmega.z(), 1e-2);
    }
}
