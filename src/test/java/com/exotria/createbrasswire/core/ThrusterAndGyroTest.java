package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath;
import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath.FuelProfile;
import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath.GyroStep;
import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath.ThrusterStep;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link ThrusterAndGyroMath} backing Survival Thrusters and Brass Flywheel Gyro.
 */
class ThrusterAndGyroTest {

    @Test
    void fuelProfilesAndProportionalBurnWorkForLavaBiofuelAndHydroJet() {
        FuelProfile lava = ThrusterAndGyroMath.resolveFuelProfile("minecraft:lava");
        FuelProfile biofuel = ThrusterAndGyroMath.resolveFuelProfile("createaddition:bioethanol_fuel");
        FuelProfile water = ThrusterAndGyroMath.resolveFuelProfile("minecraft:water");

        assertEquals(1.0, lava.thrustMultiplier(), 1e-6);
        assertTrue(biofuel.thrustMultiplier() > lava.thrustMultiplier());
        assertTrue(water.hydroJet());

        ThrusterStep full = ThrusterAndGyroMath.stepThruster(new Vec3d(0, 1, 0), lava, 1000);
        ThrusterStep half = ThrusterAndGyroMath.stepThruster(new Vec3d(0, 0.5, 0), lava, 1000);
        assertTrue(full.thrusting());
        assertEquals(full.burnMbThisTick() * 0.5, half.burnMbThisTick(), 1e-6);

        // Empty tank -> zero thrust
        assertFalse(ThrusterAndGyroMath.stepThruster(new Vec3d(0, 1, 0), lava, 0).thrusting());
    }

    @Test
    void vectorThrusterClampsCommandStrictlyInside40DegreeGimbalCone() {
        Vec3d mountAxis = new Vec3d(0, 1, 0);
        // Perpendicular command (90 deg off axis) must clamp to <= 40 deg off mountAxis
        Vec3d clamped = ThrusterAndGyroMath.clampToGimbalCone(new Vec3d(1, 0, 0), mountAxis);
        double cosAngle = clamped.y(); // dot with (0,1,0) since magnitude = 1
        assertEquals(Math.cos(Math.toRadians(40.0)), cosAngle, 1e-5);
    }

    @Test
    void flywheelGyroChargesFromRpmAndSaturatesWhenOverDrawn() {
        double mom = 0.0;
        for (int i = 0; i < 200; i++) {
            GyroStep s = ThrusterAndGyroMath.stepFlywheelGyro(mom, 128.0, false, Vec3d.ZERO, 0.0);
            mom = s.nextMomentum();
        }
        assertEquals(100.0, mom, 1e-4);

        // Heavy torque demand with shaft stopped eventually drains and saturates cleanly
        boolean sawSaturated = false;
        for (int i = 0; i < 200; i++) {
            GyroStep s = ThrusterAndGyroMath.stepFlywheelGyro(mom, 0.0, false, new Vec3d(1, 0, 0), 1.0);
            mom = s.nextMomentum();
            if (s.saturated()) {
                sawSaturated = true;
            }
        }
        assertTrue(sawSaturated);
        assertEquals(0.0, mom, 1e-6);
    }
}
