package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic;
import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic.BlackBoxBuffer;
import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic.BlackBoxSample;
import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic.PlayerSnapshot;
import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic.WatchdogResult;
import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlayerTelemetryTest {

    @Test
    void optInTransponderKillSwitchGatesTelemetryAndWatchdogs() {
        PlayerSnapshot muted = new PlayerSnapshot(
                true, false, "Exo", new Vec3d(10, 64, 20), new Vec3d(0, 0, 1),
                "minecraft:overworld", "minecraft:plains", 4.0, 20.0, 3.0, 0.1, 0, true, 100L);
        assertFalse(muted.isLinked());
        WatchdogResult unlinked = PlayerTelemetryLogic.evaluateWatchdogs(muted, 6.0);
        assertFalse(unlinked.linked());
        assertFalse(unlinked.lowHealth());
        assertEquals("NO LINK", unlinked.statusSummary());

        PlayerSnapshot active = new PlayerSnapshot(
                true, true, "Exo", new Vec3d(10, 64, 20), new Vec3d(0, 0, 1),
                "minecraft:overworld", "minecraft:plains", 5.0, 20.0, 4.0, 0.2, 32, true, 105L);
        assertTrue(active.isLinked());
        WatchdogResult wd = PlayerTelemetryLogic.evaluateWatchdogs(active, 6.0);
        assertTrue(wd.linked());
        assertTrue(wd.lowHealth());
        assertTrue(wd.lowFood());
        assertTrue(wd.lowAir());
        assertEquals(32, wd.watchedItemCount());
        assertTrue(wd.watchedEffectActive());
        assertTrue(wd.statusSummary().contains("LOW_HP"));
        assertTrue(wd.statusSummary().contains("EFFECT"));
    }

    @Test
    void downlinkChimeAndToastEnforceRisingEdgeAndRateLimit() {
        assertTrue(PlayerTelemetryLogic.shouldFireChime(false, true, 100L, 0L));
        assertFalse(PlayerTelemetryLogic.shouldFireChime(true, true, 105L, 0L)); // not rising edge
        assertFalse(PlayerTelemetryLogic.shouldFireChime(false, true, 110L, 100L)); // within 20t cooldown
        assertTrue(PlayerTelemetryLogic.shouldFireChime(false, true, 120L, 100L)); // cooldown elapsed

        assertTrue(PlayerTelemetryLogic.shouldFireToast("", "Return to dock!", false, false, 100L, 0L));
        assertFalse(PlayerTelemetryLogic.shouldFireToast("Return to dock!", "Return to dock!", false, false, 130L, 100L));
        assertTrue(PlayerTelemetryLogic.shouldFireToast("Return to dock!", "Return to dock!", false, true, 130L, 100L));
        assertFalse(PlayerTelemetryLogic.shouldFireToast("", "   ", false, true, 200L, 0L));
    }

    @Test
    void blackBoxRingBufferEnforcesMaxSamplesAndExportsLogBuffer() {
        BlackBoxBuffer bb = new BlackBoxBuffer(10);
        for (int i = 0; i < 15; i++) {
            bb.record(new BlackBoxSample(i * 5L, new Vec3d(i, 64, -i), 20.0 - i, "minecraft:overworld", i > 10 ? "LOW_HP" : "NOMINAL"));
        }
        assertEquals(10, bb.size());
        LogBuffer log = bb.toLogBuffer(5);
        assertEquals(5, log.size());
        assertTrue(log.entries().getLast().message().contains("LOW_HP"));
        assertEquals(1, log.entries().getLast().severity());
    }

    @Test
    void resourceIdNormalizationDefaultsToMinecraftNamespace() {
        assertEquals("minecraft:torch", PlayerTelemetryLogic.normalizeResourceId(" torch "));
        assertEquals("create_brasswire:brass_transponder", PlayerTelemetryLogic.normalizeResourceId("Create_Brasswire:Brass_Transponder"));
        assertEquals("", PlayerTelemetryLogic.normalizeResourceId("   "));
    }
}
