package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.sensor.BreachDetectorRegistry;
import com.exotria.createbrasswire.core.sensor.BreachFifoQueue;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link BreachDetectorRegistry}, {@link BreachFifoQueue}, and {@link ZoneCensusMath}.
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
    void batchExplosionDispatchFiltersPerDetectorAndInvokesOnce() {
        NodeAddr hullA = NodeAddr.of(0, 64, 0, 0);
        AtomicInteger callbackCount = new AtomicInteger();
        BreachFifoQueue queue = new BreachFifoQueue();

        BreachDetectorRegistry.registerBatchOrUpdate(
                "minecraft:overworld", hullA, new Vec3d(0.5, 64.5, 0.5), 6.0,
                hits -> {
                    callbackCount.incrementAndGet();
                    queue.enqueueAll(hits);
                });

        List<Vec3d> blastBlocks = List.of(
                new Vec3d(1.5, 64.5, 0.5),  // inside (dist 1)
                new Vec3d(2.5, 64.5, 0.5),  // inside (dist 2)
                new Vec3d(18.5, 64.5, 0.5), // outside radius (dist 18)
                new Vec3d(1.2, 64.8, 0.1),  // duplicate integer block cell (1, 64, 0)
                new Vec3d(3.5, 65.5, 0.5)   // inside
        );

        int notified = BreachDetectorRegistry.notifyBreaches("minecraft:overworld", blastBlocks);
        assertEquals(1, notified);
        assertEquals(1, callbackCount.get(), "Multi-block blast must notify detector in a single batch callback");
        assertEquals(3, queue.size());
        assertEquals(new Vec3d(1.5, 64.5, 0.5), queue.headOrZero(), "Head must stay at first breached block");
    }

    @Test
    void fifoQueueEnforces32CapPreservesHeadAndStepsOnPopNextRisingEdge() {
        BreachFifoQueue queue = new BreachFifoQueue();
        for (int i = 0; i < 40; i++) {
            boolean accepted = queue.enqueue(new Vec3d(i + 0.5, 64.5, 0.5));
            assertEquals(i < BreachFifoQueue.DEFAULT_CAPACITY, accepted);
        }
        assertEquals(32, queue.size());
        assertEquals(new Vec3d(0.5, 64.5, 0.5), queue.headOrZero(), "Overflow must not evict active head");

        // Rising edge on PopNext advances head 0.5 -> 1.5
        assertTrue(queue.evaluateSignals(false, true));
        assertEquals(31, queue.size());
        assertEquals(new Vec3d(1.5, 64.5, 0.5), queue.headOrZero());

        // Holding PopNext high does not double-pop
        assertFalse(queue.evaluateSignals(false, true));
        assertEquals(31, queue.size());

        // Falling then rising PopNext advances 1.5 -> 2.5
        assertFalse(queue.evaluateSignals(false, false));
        assertTrue(queue.evaluateSignals(false, true));
        assertEquals(30, queue.size());
        assertEquals(new Vec3d(2.5, 64.5, 0.5), queue.headOrZero());

        // Popped cell (0, 64, 0) can now be re-queued if breached again later
        assertTrue(queue.enqueue(new Vec3d(0.5, 64.5, 0.5)));
        assertEquals(31, queue.size());

        // Rising Reset clears entire alarm/queue immediately
        assertTrue(queue.evaluateSignals(true, true));
        assertTrue(queue.isEmpty());
        assertEquals(0, queue.size());
        assertEquals(Vec3d.ZERO, queue.headOrZero());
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
