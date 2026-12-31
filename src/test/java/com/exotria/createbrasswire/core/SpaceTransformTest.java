package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.sable.SpaceTransform;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpaceTransformTest {

    private static final double EPS = 1e-6;

    @Test
    void identityTransformIsNoOp() {
        Vec3d p = new Vec3d(3.5, -2.0, 9.25);
        assertTrue(SpaceTransform.IDENTITY.isIdentity());
        assertEquals(p, SpaceTransform.IDENTITY.localPointToWorld(p));
        assertEquals(p, SpaceTransform.IDENTITY.worldPointToLocal(p));
        assertEquals(p, SpaceTransform.IDENTITY.localDirectionToWorld(p));
        assertEquals(p, SpaceTransform.IDENTITY.worldDirectionToLocal(p));
        assertEquals(OrientationMath.EulerAngles.ZERO, SpaceTransform.IDENTITY.orientation());
    }

    @Test
    void yawNinetyDegreesRotatesPointsAndDirectionsExactly() {
        // +90 deg around +Y maps local +X (1, 0, 0) -> world -Z (0, 0, -1)
        double half = Math.toRadians(90.0) * 0.5;
        SpaceTransform ship = SpaceTransform.of(
                new Vec3d(10.0, 64.0, 10.0),
                new Vec3d(100.0, 80.0, -50.0),
                0.0, Math.sin(half), 0.0, Math.cos(half)
        );
        assertFalse(ship.isIdentity());

        // Point 4 blocks along local +X from anchor -> 4 blocks along world -Z from worldAnchor
        Vec3d worldPt = ship.localPointToWorld(new Vec3d(14.0, 66.0, 10.0));
        assertVecEquals(new Vec3d(100.0, 82.0, -54.0), worldPt);

        // Inverse returns original local point
        Vec3d backLocal = ship.worldPointToLocal(worldPt);
        assertVecEquals(new Vec3d(14.0, 66.0, 10.0), backLocal);

        // Direction transform ignores anchor translation
        Vec3d worldDir = ship.localDirectionToWorld(new Vec3d(1.0, 0.0, 0.0));
        assertVecEquals(new Vec3d(0.0, 0.0, -1.0), worldDir);
        assertVecEquals(new Vec3d(1.0, 0.0, 0.0), ship.worldDirectionToLocal(worldDir));

        assertEquals(90.0, ship.orientation().yawDeg(), 1e-4);
    }

    @Test
    void arbitraryQuaternionRoundTripsBetweenTwoSublevelFrames() {
        // Unnormalized quaternion to verify automatic normalization
        SpaceTransform shipA = SpaceTransform.of(
                new Vec3d(1.0, 2.0, 3.0),
                new Vec3d(50.0, 100.0, -25.0),
                0.3, -0.5, 0.2, 0.8
        );
        SpaceTransform shipB = SpaceTransform.of(
                new Vec3d(-4.0, 5.0, 6.0),
                new Vec3d(60.0, 95.0, -15.0),
                -0.2, 0.6, 0.1, 0.7
        );

        Vec3d ptInA = new Vec3d(7.5, -1.25, 11.0);
        Vec3d ptInB = SpaceTransform.projectBetween(shipA, shipB, ptInA);
        Vec3d roundTripA = SpaceTransform.projectBetween(shipB, shipA, ptInB);
        assertVecEquals(ptInA, roundTripA);

        Vec3d dirInA = new Vec3d(0.6, -0.8, 0.0);
        Vec3d dirInB = SpaceTransform.projectDirectionBetween(shipA, shipB, dirInA);
        Vec3d roundTripDir = SpaceTransform.projectDirectionBetween(shipB, shipA, dirInB);
        assertVecEquals(dirInA, roundTripDir);
    }

    @Test
    void worldRangeCheckUsesProjectedWorldSpaceCoordinates() {
        SpaceTransform ship = SpaceTransform.translation(new Vec3d(20.0, 0.0, 0.0));
        // Local (0,0,0) on ship is at world (20,0,0) — 5 blocks away from world (25,0,0)
        assertEquals(25.0, SpaceTransform.worldDistanceSquared(
                ship, Vec3d.ZERO, SpaceTransform.IDENTITY, new Vec3d(25.0, 0.0, 0.0)), EPS);
        assertTrue(SpaceTransform.isWithinWorldRange(
                ship, Vec3d.ZERO, SpaceTransform.IDENTITY, new Vec3d(25.0, 0.0, 0.0), 5.0));
        assertFalse(SpaceTransform.isWithinWorldRange(
                ship, Vec3d.ZERO, SpaceTransform.IDENTITY, new Vec3d(25.0, 0.0, 0.0), 4.99));
    }

    @Test
    void sanitizesDegenerateQuaternionsAndNonFiniteInputs() {
        SpaceTransform zeroQuat = SpaceTransform.of(Vec3d.ZERO, new Vec3d(5.0, 0.0, 0.0), 0.0, 0.0, 0.0, 0.0);
        assertVecEquals(new Vec3d(6.0, 0.0, 0.0), zeroQuat.localPointToWorld(new Vec3d(1.0, 0.0, 0.0)));

        SpaceTransform nanQuat = SpaceTransform.of(
                new Vec3d(Double.NaN, 0.0, 0.0),
                new Vec3d(Double.POSITIVE_INFINITY, 2.0, 0.0),
                Double.NaN, 1.0, 0.0, 0.0
        );
        assertVecEquals(new Vec3d(0.0, 2.0, 0.0), nanQuat.localPointToWorld(Vec3d.ZERO));
        assertFalse(SpaceTransform.isWithinWorldRange(SpaceTransform.IDENTITY, Vec3d.ZERO, SpaceTransform.IDENTITY, Vec3d.ZERO, Double.NaN));
    }

    private static void assertVecEquals(Vec3d expected, Vec3d actual) {
        assertEquals(expected.x(), actual.x(), EPS, "x mismatch");
        assertEquals(expected.y(), actual.y(), EPS, "y mismatch");
        assertEquals(expected.z(), actual.z(), EPS, "z mismatch");
    }
}
