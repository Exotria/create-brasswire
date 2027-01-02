package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.sensor.ProximityAndRangeMath;
import com.exotria.createbrasswire.core.sensor.ProximityAndRangeMath.ProximityCandidate;
import com.exotria.createbrasswire.core.sensor.ProximityAndRangeMath.ProximityResult;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link ProximityAndRangeMath} and Tier 2 registration of
 * {@code chip:sublevel_proximity} and {@code chip:ultrasonic_rangefinder}.
 */
class ProximityAndUltrasonicTest {

    @Test
    void proximitySelectsNearestWithinRadius() {
        Vec3d origin = new Vec3d(10, 64, 10);
        TargetRef near = TargetRef.ofSublevel(UUID.randomUUID(), "minecraft:overworld", "Skiff-A");
        TargetRef far = TargetRef.ofSublevel(UUID.randomUUID(), "minecraft:overworld", "Freighter-B");
        TargetRef outside = TargetRef.ofSublevel(UUID.randomUUID(), "minecraft:overworld", "Distant-C");

        ProximityResult res = ProximityAndRangeMath.selectClosest(origin, 20.0, List.of(
                new ProximityCandidate(far, new Vec3d(25, 64, 10)),
                new ProximityCandidate(near, new Vec3d(13, 64, 14)),
                new ProximityCandidate(outside, new Vec3d(60, 64, 10))
        ));

        assertTrue(res.detected());
        assertEquals(2, res.count());
        assertEquals(near, res.closestTarget());
        assertEquals(5.0, res.distance(), 1e-6);
        assertEquals(new Vec3d(3, 0, 4), res.relativeDelta());
    }

    @Test
    void clampsProximityAndUltrasonicRangesSafely() {
        assertEquals(2.0, ProximityAndRangeMath.clampProximityRadius(0.5), 1e-6);
        assertEquals(48.0, ProximityAndRangeMath.clampProximityRadius(999.0), 1e-6);
        assertEquals(16.0, ProximityAndRangeMath.clampProximityRadius(0.0), 1e-6);

        assertEquals(1.0, ProximityAndRangeMath.clampUltrasonicRange(0.1), 1e-6);
        assertEquals(16.0, ProximityAndRangeMath.clampUltrasonicRange(128.0), 1e-6);
        assertEquals(16.0, ProximityAndRangeMath.clampUltrasonicRange(Double.NaN), 1e-6);
    }

    @Test
    void catalogRegistersBothAsTier2() {
        var prox = ChipCatalog.byIdOrNull("chip:sublevel_proximity");
        var ultra = ChipCatalog.byIdOrNull("chip:ultrasonic_rangefinder");
        assertNotNull(prox);
        assertNotNull(ultra);
        assertEquals(ChipTier.TIER_2, prox.tier());
        assertEquals(ChipTier.TIER_2, ultra.tier());
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("sublevel_proximity", ""));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("ultrasonic_rangefinder", ""));
    }
}
