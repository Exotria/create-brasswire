package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.sensor.BreachDetectorRegistry;
import com.exotria.createbrasswire.core.sensor.ZoneCensusMath;
import com.exotria.createbrasswire.core.sensor.ZoneCensusMath.Candidate;
import com.exotria.createbrasswire.core.sensor.ZoneCensusMath.Category;
import com.exotria.createbrasswire.core.sensor.ZoneCensusMath.CensusResult;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link BreachDetectorRegistry} and {@link ZoneCensusMath}.
 */
class BreachAndZoneCensusTest {

    @AfterEach
    void tearDown() {
        BreachDetectorRegistry.clearAll();
    }

    @Test
    void breachDetectorNotifiesWithinRadiusAndIsolatesDimensions() {
        NodeAddr a = NodeAddr.of(0, 64, 0, 0);
        NodeAddr b = NodeAddr.of(20, 64, 0, 1);
        AtomicReference<Vec3d> hitA = new AtomicReference<>();
        AtomicReference<Vec3d> hitB = new AtomicReference<>();

        BreachDetectorRegistry.registerOrUpdate("minecraft:overworld", a, new Vec3d(0, 64, 0), 8.0, hitA::set);
        BreachDetectorRegistry.registerOrUpdate("minecraft:overworld", b, new Vec3d(20, 64, 0), 8.0, hitB::set);

        int count = BreachDetectorRegistry.notifyBreach("minecraft:overworld", new Vec3d(3, 64, 4)); // dist = 5
        assertEquals(1, count);
        assertEquals(new Vec3d(3, 64, 4), hitA.get());
        assertNull(hitB.get());

        // Different dimension never fires
        assertEquals(0, BreachDetectorRegistry.notifyBreach("minecraft:the_nether", new Vec3d(0, 64, 0)));

        // Radius clamps strictly to [2, 24]
        assertEquals(2.0, BreachDetectorRegistry.clampRadius(0.25), 1e-6);
        assertEquals(24.0, BreachDetectorRegistry.clampRadius(99.0), 1e-6);
    }

    @Test
    void zoneCensusEnforces64EntityCapAndFindsClosest() {
        Vec3d origin = new Vec3d(0, 64, 0);
        List<Candidate> flood = new ArrayList<>();
        TargetRef nearest = TargetRef.ofEntity(UUID.randomUUID(), "minecraft:overworld", "Frank the Volunteer");
        flood.add(new Candidate(nearest, new Vec3d(2, 64, 0)));
        for (int i = 0; i < 150; i++) {
            flood.add(new Candidate(TargetRef.ofEntity(UUID.randomUUID(), "minecraft:overworld", "Drop" + i), new Vec3d(5 + i * 0.1, 64, 0)));
        }

        CensusResult res = ZoneCensusMath.summarize(origin, flood);
        assertTrue(res.triggered());
        assertEquals(ZoneCensusMath.HARD_ENTITY_CAP, res.count());
        assertEquals(nearest, res.closestTarget());
        assertEquals(2.0, res.closestDist(), 1e-6);

        // Bounds & category cycling
        assertEquals(16.0, ZoneCensusMath.clampHalfXZ(50.0), 1e-6);
        assertEquals(4.0, ZoneCensusMath.clampHalfXZ(0.0), 1e-6);
        assertEquals(Category.PASSIVES, Category.HOSTILES.next());
        assertEquals(Category.HOSTILES, Category.ALL_LIVING.next());
    }

    @Test
    void catalogRegistersBreachDetectorAndZoneCensus() {
        var breach = ChipCatalog.byIdOrNull("chip:breach_detector");
        var census = ChipCatalog.byIdOrNull("chip:zone_census");
        assertNotNull(breach);
        assertNotNull(census);
        assertEquals(ChipTier.TIER_1, breach.tier());
        assertEquals(ChipTier.TIER_2, census.tier());
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("zone_census", ""));
    }
}
