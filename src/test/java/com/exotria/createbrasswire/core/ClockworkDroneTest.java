package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.FlightStepResult;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.TouchButtonState;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.WhiskerReadings;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Priority 5C {@code Programmable Clockwork Drones} &amp; {@code Brass Drone Dock}:
 * PD hover flight controller, fail-safe feather-glide on 0% charge or signal loss, ultrasonic
 * whisker deflection, dock snap &amp; fast recharge, and interactive touchscreen button cycling.
 */
class ClockworkDroneTest {

    @Test
    void pdFlightConvergesBoundedAndFeatherGlidesOnZeroChargeOrSignalLoss() {
        FlightStepResult active = ClockworkDroneLogic.computeFlightStep(
                new Vec3d(0, 64, 0), Vec3d.ZERO, new Vec3d(20, 68, 0), new Vec3d(20, 68, 0), 500, true, true);
        assertFalse(active.featherGliding());
        assertTrue(active.nextVelocity().x() > 0.0 && active.nextVelocity().y() > 0.0);
        double spd = Math.sqrt(
                active.nextVelocity().x() * active.nextVelocity().x()
                        + active.nextVelocity().y() * active.nextVelocity().y()
                        + active.nextVelocity().z() * active.nextVelocity().z());
        assertTrue(spd <= ClockworkDroneLogic.MAX_FLIGHT_SPEED + 1e-6);
        assertEquals(499, active.nextCharge());

        FlightStepResult deadBattery = ClockworkDroneLogic.computeFlightStep(
                new Vec3d(0, 64, 0), new Vec3d(0.2, 0.0, 0.0), new Vec3d(10, 70, 0), null, 0, true, true);
        assertTrue(deadBattery.featherGliding());
        assertTrue(deadBattery.nextVelocity().y() < 0.0 && deadBattery.nextVelocity().y() >= ClockworkDroneLogic.FEATHER_GLIDE_VY - 1e-6);

        FlightStepResult noLink = ClockworkDroneLogic.computeFlightStep(
                new Vec3d(0, 64, 0), Vec3d.ZERO, new Vec3d(10, 70, 0), null, 800, false, false);
        assertTrue(noLink.featherGliding());
    }

    @Test
    void whiskerDeflectionDockSnapRechargeAndTouchButtonsWork() {
        // Wall straight ahead (0.5m) while facing +Z (yaw 0) pushes back along -Z
        Vec3d defl = ClockworkDroneLogic.computeWhiskerDeflection(new WhiskerReadings(0.5, 6.0, 6.0, 6.0), 0.0);
        assertTrue(defl.z() < 0.0, "Close front obstacle must deflect drone backward");

        assertTrue(ClockworkDroneLogic.isWithinDockSnap(new Vec3d(0.5, 65.2, 0.5), new Vec3d(0.5, 65.15, 0.5)));
        assertFalse(ClockworkDroneLogic.isWithinDockSnap(new Vec3d(5.0, 65.2, 0.5), new Vec3d(0.5, 65.15, 0.5)));

        assertEquals(525, ClockworkDroneLogic.stepDockRecharge(500));
        assertEquals(ClockworkDroneLogic.MAX_CHARGE, ClockworkDroneLogic.stepDockRecharge(995));

        assertEquals(TouchButtonState.HOLD, TouchButtonState.FOLLOW.next());
        assertEquals(TouchButtonState.RECALL, TouchButtonState.HOLD.next());
        assertEquals(TouchButtonState.FOLLOW, TouchButtonState.RECALL.next());
    }
}
