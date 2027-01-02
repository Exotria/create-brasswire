package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.physics.CreativePhysicsLogic;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CreativePhysicsTest {

    @Test
    void forceAndTorqueClampsSanitizeNaNAndEnforceMaxMagnitude() {
        Vec3d clamped = CreativePhysicsLogic.clampVector(new Vec3d(300, 400, 0), 100.0);
        assertEquals(60.0, clamped.x(), 1e-6);
        assertEquals(80.0, clamped.y(), 1e-6);
        assertEquals(0.0, clamped.z(), 1e-6);

        Vec3d nanSafe = CreativePhysicsLogic.clampVector(new Vec3d(Double.NaN, 10.0, Double.POSITIVE_INFINITY), 50.0);
        assertEquals(0.0, nanSafe.x(), 1e-6);
        assertEquals(10.0, nanSafe.y(), 1e-6);
        assertEquals(0.0, nanSafe.z(), 1e-6);
    }

    @Test
    void keepUprightDrivesPitchAndRollTowardZero() {
        Vec3d t = CreativePhysicsLogic.computeKeepUprightTorque(22.5, -45.0, 1.0, 90.0);
        assertTrue(t.x() < 0.0, "Positive pitch needs negative restoring torque");
        assertTrue(t.z() > 0.0, "Negative roll needs positive restoring torque");
        assertTrue(Math.sqrt(t.lengthSquared()) <= 90.0 + 1e-6);

        assertEquals(Vec3d.ZERO, CreativePhysicsLogic.computeKeepUprightTorque(30.0, 30.0, 0.0, 90.0));
    }

    @Test
    void hoverballAltitudeHoldComputesDampedVerticalForce() {
        double lift = CreativePhysicsLogic.computeHoverForceY(60.0, 70.0, 0.0, 2.0, 0.8, 50.0);
        assertTrue(lift > 0.0 && lift <= 50.0);

        double brake = CreativePhysicsLogic.computeHoverForceY(70.0, 70.0, 5.0, 2.0, 1.0, 50.0);
        assertTrue(brake < 0.0, "Upward velocity at target Y should apply downward damping");
    }

    @Test
    void portalDestinationAndChunkloaderRadiusEnforceServerClamps() {
        var ok = CreativePhysicsLogic.validatePortalDestination(new Vec3d(0, 64, 0), new Vec3d(100, 64, 0), true, 512.0);
        assertTrue(ok.allowed());
        assertEquals(100.0, ok.distance(), 1e-6);

        var far = CreativePhysicsLogic.validatePortalDestination(new Vec3d(0, 64, 0), new Vec3d(900, 64, 0), true, 512.0);
        assertFalse(far.allowed());
        assertEquals("EXCEEDS_MAX_DISTANCE", far.faultReason());

        var disabled = CreativePhysicsLogic.validatePortalDestination(new Vec3d(0, 64, 0), new Vec3d(10, 64, 0), false, 512.0);
        assertFalse(disabled.allowed());
        assertEquals("PORTAL_DISABLED", disabled.faultReason());

        assertEquals(1, CreativePhysicsLogic.clampChunkloaderRadius(5, 1));
        assertEquals(9, CreativePhysicsLogic.chunkCountForRadius(1));
        assertEquals(1, CreativePhysicsLogic.chunkCountForRadius(0));
    }

    @Test
    void allFourCreativeMicroChipsAreRegisteredAsCreativeOnly() {
        for (String id : new String[]{
                "chip:apply_force", "chip:apply_ang_force", "chip:keep_upright", "chip:sable_directory"
        }) {
            var entry = ChipCatalog.byIdOrNull(id);
            assertNotNull(entry, "Missing catalog entry: " + id);
            assertTrue(entry.creativeOnly(), id + " must be marked creativeOnly");
        }
        assertFalse(ChipCatalog.byIdOrNull("chip:ultrasonic_rangefinder").creativeOnly());
    }
}
