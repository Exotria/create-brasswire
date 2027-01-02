package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.sensor.GimbalBarrelLogic;
import com.exotria.createbrasswire.core.sensor.GimbalBarrelLogic.BarrelKind;
import com.exotria.createbrasswire.core.sensor.GimbalBarrelLogic.FireDecision;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Priority 5C swappable Tier 3 {@code Brass Gimbal Aimer} barrels:
 * Point-Defense Flak, Searchlight, Grapple/Net, Potion/Extinguisher, and Focused Resonant Emitter.
 */
class GimbalBarrelsTest {

    @Test
    void barrelCooldownChargeAndPassiveRechargeWork() {
        FireDecision first = GimbalBarrelLogic.evaluateFire(BarrelKind.FLAK, true, 100, -100L, 100L);
        assertTrue(first.shouldFire());
        assertEquals(100 - BarrelKind.FLAK.fireCost(), first.nextCharge());
        assertEquals(100L, first.nextLastFireTick());

        // Immediate retry blocked by cooldown
        FireDecision tooSoon = GimbalBarrelLogic.evaluateFire(BarrelKind.FLAK, true, first.nextCharge(), first.nextLastFireTick(), 105L);
        assertFalse(tooSoon.shouldFire());

        // Passive recharge restores charge when Fire=0
        FireDecision regen = GimbalBarrelLogic.evaluateFire(BarrelKind.FLAK, false, 50, 100L, 120L);
        assertFalse(regen.shouldFire());
        assertEquals(50 + BarrelKind.FLAK.regenPer4Hz(), regen.nextCharge());

        // Empty capacitor refuses to fire
        FireDecision empty = GimbalBarrelLogic.evaluateFire(BarrelKind.GRAPPLE_NET, true, 2, -100L, 100L);
        assertFalse(empty.shouldFire());
    }

    @Test
    void barrelConeInterceptDistinguishesInConeOutOfConeAndOutOfRange() {
        Vec3d origin = new Vec3d(0, 64, 0);
        Vec3d aim = new Vec3d(0, 0, -1);

        assertTrue(GimbalBarrelLogic.isPointInBarrelCone(origin, aim, new Vec3d(0.5, 64.2, -10.0), 18.0, 12.0));
        assertFalse(GimbalBarrelLogic.isPointInBarrelCone(origin, aim, new Vec3d(10.0, 64.0, -5.0), 18.0, 12.0),
                "Target far off-axis must be outside cone");
        assertFalse(GimbalBarrelLogic.isPointInBarrelCone(origin, aim, new Vec3d(0.0, 64.0, -25.0), 18.0, 12.0),
                "Target past max range must be rejected");
        assertFalse(GimbalBarrelLogic.isPointInBarrelCone(origin, aim, new Vec3d(0.0, 64.0, 10.0), 18.0, 12.0),
                "Target behind barrel must be rejected");
    }

    @Test
    void grapplePullVectorIsBoundedAndResonantFreqClampsSafely() {
        Vec3d pull = GimbalBarrelLogic.computeGrapplePullVelocity(new Vec3d(0, 64, 0), new Vec3d(10, 64, 0), 5.0);
        assertTrue(pull.x() < 0.0 && Math.abs(pull.x()) <= 0.851);
        assertTrue(pull.y() <= 0.351);

        assertEquals(28_000.0, GimbalBarrelLogic.clampResonantFrequency(Double.NaN), 1e-6);
        assertEquals(64_000.0, GimbalBarrelLogic.clampResonantFrequency(999_999.0), 1e-6);
        assertEquals(12.0, GimbalBarrelLogic.clampResonantFrequency(12.0), 1e-6);
    }
}
