package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.camera.WireCameraLogic;
import com.exotria.createbrasswire.core.camera.WireCameraLogic.CameraPose;
import com.exotria.createbrasswire.core.camera.WireCameraLogic.YawPitch;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WireCameraLogicTest {

    @Test
    void dollyOffsetClampsToServerMaxTetherRadius() {
        Vec3d clamped = WireCameraLogic.clampDollyOffset(new Vec3d(100, 0, 0), 24.0);
        assertEquals(24.0, clamped.x(), 1e-4);
        assertEquals(0.0, clamped.y(), 1e-4);

        // Even if config tried to exceed hard ceiling 32, caps cleanly
        Vec3d hardCapped = WireCameraLogic.clampDollyOffset(new Vec3d(0, 50, 0), 99.0);
        assertEquals(32.0, hardCapped.y(), 1e-4);
    }

    @Test
    void losBackoffPullsLensBackFromSolidWallsToPreventXray() {
        Vec3d origin = new Vec3d(0, 64, 0);
        Vec3d wallHit = new Vec3d(10, 64, 0);
        Vec3d safe = WireCameraLogic.applyLosBackoff(origin, wallHit);
        assertEquals(9.75, safe.x(), 1e-4);

        // Very close wall snaps back to origin safely
        Vec3d tinyHit = new Vec3d(0.1, 64, 0);
        assertEquals(origin, WireCameraLogic.applyLosBackoff(origin, tinyHit));
    }

    @Test
    void lookAtModeComputesExactYawPitchAndViewDirection() {
        // Looking directly East (+X) from origin -> Minecraft yaw = -90, pitch = 0
        YawPitch east = WireCameraLogic.computeLookAtAngles(new Vec3d(0, 64, 0), new Vec3d(10, 64, 0));
        assertEquals(-90.0, east.yawDeg(), 1e-3);
        assertEquals(0.0, east.pitchDeg(), 1e-3);

        // Looking 45 deg down toward South (+Z) -> yaw = 0, pitch = +45
        YawPitch downSouth = WireCameraLogic.computeLookAtAngles(new Vec3d(0, 64, 0), new Vec3d(0, 54, 10));
        assertEquals(0.0, downSouth.yawDeg(), 1e-3);
        assertEquals(45.0, downSouth.pitchDeg(), 1e-3);

        CameraPose pose = WireCameraLogic.resolvePose(
                new Vec3d(0, 64, 0), 180.0, 0.0, 0.0, 0.0, 0.0, 4.0,
                true, false, true, new Vec3d(0, 64, 10));
        Vec3d dir = pose.viewDirection();
        assertEquals(0.0, dir.x(), 1e-4);
        assertEquals(0.0, dir.y(), 1e-4);
        assertEquals(1.0, dir.z(), 1e-4);
        assertEquals(4.0, pose.zoom(), 1e-4);
    }

    @Test
    void zoomScalesFovSafelyWithoutInvertingOrCrashing() {
        assertEquals(70.0, WireCameraLogic.computeZoomedFov(70.0, 1.0), 1e-4);
        assertEquals(35.0, WireCameraLogic.computeZoomedFov(70.0, 2.0), 1e-4);
        assertEquals(10.0, WireCameraLogic.computeZoomedFov(70.0, 99.0), 1e-4);
    }
}
