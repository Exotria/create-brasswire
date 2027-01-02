package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.tool.HandheldToolsLogic;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HandheldToolsTest {

    @AfterEach
    void cleanup() {
        WirelessTransceiverRegistry.clearAll();
    }

    @Test
    void spectrumBearingAndArrowPointAccuratelyAcrossCardinals() {
        Vec3d origin = new Vec3d(0, 64, 0);
        // Player facing South (yaw = 0 -> +Z)
        assertEquals("↑", HandheldToolsLogic.bearingToArrow(
                HandheldToolsLogic.computeRelativeBearingDeg(origin, 0f, new Vec3d(0, 64, 20))));
        assertEquals("↓", HandheldToolsLogic.bearingToArrow(
                HandheldToolsLogic.computeRelativeBearingDeg(origin, 0f, new Vec3d(0, 64, -20))));
        // Facing South (+Z), West (-X) is to the player's RIGHT!
        assertEquals("→", HandheldToolsLogic.bearingToArrow(
                HandheldToolsLogic.computeRelativeBearingDeg(origin, 0f, new Vec3d(-20, 64, 0))));
        assertEquals("←", HandheldToolsLogic.bearingToArrow(
                HandheldToolsLogic.computeRelativeBearingDeg(origin, 0f, new Vec3d(20, 64, 0))));
    }

    @Test
    void spectrumSnifferRanksActiveTransmittersBySignalStrength() {
        WirelessTransceiverRegistry.registerOrUpdate(
                "minecraft:overworld", "beacon-far", 2,
                NodeAddr.of(new GridPos(80, 64, 0), 0), new Vec3d(80, 64, 0), 128.0, true, WireValue.ofNumber(1), null);
        WirelessTransceiverRegistry.registerOrUpdate(
                "minecraft:overworld", "beacon-near", 0,
                NodeAddr.of(new GridPos(12, 64, 0), 0), new Vec3d(12, 64, 0), 64.0, true, WireValue.ofNumber(1), null);

        var sniffed = WirelessTransceiverRegistry.sniffActiveTransmitters("minecraft:overworld", new Vec3d(0, 64, 0), 128.0);
        assertEquals(2, sniffed.size());
        assertEquals("beacon-near", sniffed.get(0).networkKey());
        assertTrue(sniffed.get(0).signalStrength() > sniffed.get(1).signalStrength());
    }

    @Test
    void signalBarAndDesignatorActionBarFormatCleanly() {
        assertEquals("[█████]", HandheldToolsLogic.formatSignalBar(1.0));
        assertEquals("[░░░░░]", HandheldToolsLogic.formatSignalBar(0.0));
        String ping = HandheldToolsLogic.formatDesignatorActionBar(false, 24.5, new Vec3d(10, 64, -5), "Zombie");
        assertTrue(ping.contains("[PING]") && ping.contains("24.5m") && ping.contains("Zombie"));
    }
}
