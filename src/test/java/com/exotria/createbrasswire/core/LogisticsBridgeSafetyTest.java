package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.logistics.StockPollGuard;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LogisticsBridgeSafetyTest {

    @Test
    void holdsPreviousCountWhenContributingLinksDropsToZero() {
        var healthy = StockPollGuard.resolve(0, 512, 3);
        assertTrue(healthy.networkReady());
        assertEquals(512, healthy.count());
        assertEquals(3, healthy.contributingLinks());

        var unloaded = StockPollGuard.resolve(healthy.count(), 0, 0);
        assertFalse(unloaded.networkReady());
        assertEquals(512, unloaded.count());
        assertEquals(0, unloaded.contributingLinks());

        var recovered = StockPollGuard.resolve(unloaded.count(), 480, 2);
        assertTrue(recovered.networkReady());
        assertEquals(480, recovered.count());
        assertEquals(2, recovered.contributingLinks());
    }
}
