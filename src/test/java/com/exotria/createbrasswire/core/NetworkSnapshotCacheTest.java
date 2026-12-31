package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.logistics.NetworkSnapshotCache;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class NetworkSnapshotCacheTest {

    @Test
    void sharesSingleSnapshotWithinTtlAndRefreshesAfterExpiry() {
        NetworkSnapshotCache<UUID, String> cache = new NetworkSnapshotCache<>(20);
        UUID netA = UUID.randomUUID();
        AtomicInteger loads = new AtomicInteger();

        // 5 bridges polling within the same 20-tick window share 1 load
        assertEquals("snap-1", cache.getOrCompute(netA, 100L, () -> "snap-" + loads.incrementAndGet()));
        assertEquals("snap-1", cache.getOrCompute(netA, 100L, () -> "snap-" + loads.incrementAndGet()));
        assertEquals("snap-1", cache.getOrCompute(netA, 119L, () -> "snap-" + loads.incrementAndGet()));
        assertEquals(1, loads.get());

        // At tick 120 (age == 20 == ttl), cache refreshes once
        assertEquals("snap-2", cache.getOrCompute(netA, 120L, () -> "snap-" + loads.incrementAndGet()));
        assertEquals(2, loads.get());
    }

    @Test
    void cachesNullResultsAndRespectsExplicitInvalidation() {
        NetworkSnapshotCache<UUID, String> cache = new NetworkSnapshotCache<>(20);
        UUID net = UUID.randomUUID();
        AtomicInteger loads = new AtomicInteger();

        assertNull(cache.getOrCompute(net, 10L, () -> {
            loads.incrementAndGet();
            return null;
        }));
        assertNull(cache.getOrCompute(net, 15L, () -> {
            loads.incrementAndGet();
            return "should-not-load";
        }));
        assertEquals(1, loads.get());

        cache.invalidate(net);
        assertEquals("online", cache.getOrCompute(net, 16L, () -> {
            loads.incrementAndGet();
            return "online";
        }));
        assertEquals(2, loads.get());
    }

    @Test
    void evictExpiredPrunesStaleNetworksOnly() {
        NetworkSnapshotCache<UUID, String> cache = new NetworkSnapshotCache<>(20);
        UUID oldNet = UUID.randomUUID();
        UUID freshNet = UUID.randomUUID();

        cache.getOrCompute(oldNet, 10L, () -> "old");
        cache.getOrCompute(freshNet, 25L, () -> "fresh");
        assertEquals(2, cache.size());

        int evicted = cache.evictExpired(35L);
        assertEquals(1, evicted);
        assertEquals(1, cache.size());
    }
}
