package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.bus.LocalGroupBusRegistry;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class OpticalBusAndBatchTest {

    @AfterEach
    void tearDown() {
        LocalGroupBusRegistry.clearAll();
    }

    @Test
    void opticalConduitPassesEightTypedChannelsAcrossNamedBusWithinRadius() {
        AtomicInteger peerCallbacks = new AtomicInteger();
        WireValue[] txA = new WireValue[8];
        txA[0] = WireValue.ofNumber(99.5);
        txA[1] = WireValue.ofString("DECK_A");
        txA[7] = WireValue.ofVector(new Vec3d(1, 2, 3));

        LocalGroupBusRegistry.upsertConduit("minecraft:overworld", new LocalGroupBusRegistry.ConduitEntry(
                "conduitB", "bridge", new Vec3d(20, 64, 0), 48.0, null, peerCallbacks::incrementAndGet));
        LocalGroupBusRegistry.upsertConduit("minecraft:overworld", new LocalGroupBusRegistry.ConduitEntry(
                "conduitA", "bridge", new Vec3d(0, 64, 0), 48.0, txA, null));

        assertEquals(1, peerCallbacks.get(), "Peer conduit should be notified when partner updates");
        var sampleB = LocalGroupBusRegistry.sampleConduit("minecraft:overworld", "conduitB", "bridge", new Vec3d(20, 64, 0), 48.0);
        assertEquals(1, sampleB.linkedPeers());
        assertEquals(99.5, sampleB.rx()[0].asNumber(), 1e-6);
        assertEquals("DECK_A", sampleB.rx()[1].asString());
        assertEquals(3.0, sampleB.rx()[7].asVector().z(), 1e-6);

        // Out-of-range conduit does not link
        var sampleFar = LocalGroupBusRegistry.sampleConduit("minecraft:overworld", "conduitFar", "bridge", new Vec3d(200, 64, 0), 48.0);
        assertEquals(0, sampleFar.linkedPeers());
    }

    @Test
    void batchReaderAggregatesSumAvgMinMaxCountCleanly() {
        LocalGroupBusRegistry.upsertBatchMember("minecraft:overworld", new LocalGroupBusRegistry.BatchEntry(
                "b1", "boilers", new Vec3d(0, 64, 0), 32.0, true, 10.0, null));
        LocalGroupBusRegistry.upsertBatchMember("minecraft:overworld", new LocalGroupBusRegistry.BatchEntry(
                "b2", "boilers", new Vec3d(5, 64, 0), 32.0, true, 30.0, null));
        LocalGroupBusRegistry.upsertBatchMember("minecraft:overworld", new LocalGroupBusRegistry.BatchEntry(
                "b3", "boilers", new Vec3d(10, 64, 0), 32.0, true, 50.0, null));
        // Reader-only member (contributesValue = false) should not skew Count/Avg!
        LocalGroupBusRegistry.upsertBatchMember("minecraft:overworld", new LocalGroupBusRegistry.BatchEntry(
                "reader", "boilers", new Vec3d(2, 64, 0), 32.0, false, 0.0, null));

        var stats = LocalGroupBusRegistry.aggregateBatch("minecraft:overworld", "boilers", new Vec3d(2, 64, 0), 32.0);
        assertEquals(3, stats.count());
        assertEquals(90.0, stats.sum(), 1e-6);
        assertEquals(30.0, stats.avg(), 1e-6);
        assertEquals(10.0, stats.min(), 1e-6);
        assertEquals(50.0, stats.max(), 1e-6);
    }

    @Test
    void actionGroupBroadcasterPushesCommandInLockstepToAllReceivers() {
        AtomicInteger rxNotified = new AtomicInteger();
        LocalGroupBusRegistry.upsertActionMember("minecraft:overworld", new LocalGroupBusRegistry.ActionEntry(
                "rx1", "bay_doors", new Vec3d(12, 64, 0), 48.0, false, WireValue.ZERO, rxNotified::incrementAndGet));
        LocalGroupBusRegistry.upsertActionMember("minecraft:overworld", new LocalGroupBusRegistry.ActionEntry(
                "rx2", "bay_doors", new Vec3d(-8, 64, 0), 48.0, false, WireValue.ZERO, rxNotified::incrementAndGet));
        rxNotified.set(0); // Reset join notification before asserting broadcast fan-out
        LocalGroupBusRegistry.upsertActionMember("minecraft:overworld", new LocalGroupBusRegistry.ActionEntry(
                "tx", "bay_doors", new Vec3d(0, 64, 0), 48.0, true, WireValue.ofString("OPEN"), null));

        assertEquals(2, rxNotified.get());
        var sample = LocalGroupBusRegistry.sampleActionGroup("minecraft:overworld", "bay_doors", new Vec3d(12, 64, 0), 48.0);
        assertTrue(sample.active());
        assertEquals(3, sample.memberCount());
        assertEquals("OPEN", sample.value().asString());
    }

    @Test
    void batchAndActionChipsAreRegisteredAtTier2() {
        assertEquals(ChipTier.TIER_2, ChipCatalog.byIdOrNull("chip:batch_reader").tier());
        assertEquals(ChipTier.TIER_2, ChipCatalog.byIdOrNull("chip:action_broadcaster").tier());
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("batch_reader", ""));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("action_broadcaster", ""));
    }
}
