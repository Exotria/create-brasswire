package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry.InterdimReceiveState;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry.MuxReceiveState;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry.ReceiveState;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry.SniffedSignal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AdvancedWirelessTest {

    @AfterEach
    void tearDown() {
        WirelessTransceiverRegistry.clearAll();
    }

    @Test
    void openBandPirateRadioBroadcastsUnkeyedAndStaysIsolatedFromKeyedLinks() {
        NodeAddr txAddr = NodeAddr.of(new GridPos(0, 64, 0), 0);
        NodeAddr rxOpen = NodeAddr.of(new GridPos(20, 64, 0), 0);
        NodeAddr rxPrivate = NodeAddr.of(new GridPos(20, 64, 5), 0);

        WirelessTransceiverRegistry.registerOrUpdate(
                "minecraft:overworld", WirelessTransceiverRegistry.OPEN_BAND_KEY, 42,
                txAddr, new Vec3d(0, 64, 0), 64.0, true, WireValue.ofString("PIRATE_PING"), null);
        WirelessTransceiverRegistry.registerOrUpdate(
                "minecraft:overworld", WirelessTransceiverRegistry.OPEN_BAND_KEY, 42,
                rxOpen, new Vec3d(20, 64, 0), 64.0, false, WireValue.ZERO, null);
        WirelessTransceiverRegistry.registerOrUpdate(
                "minecraft:overworld", "SECRET", 42,
                rxPrivate, new Vec3d(20, 64, 5), 64.0, false, WireValue.ZERO, null);

        ReceiveState openState = WirelessTransceiverRegistry.resolveReceive(
                "minecraft:overworld", WirelessTransceiverRegistry.OPEN_BAND_KEY, 42, rxOpen, new Vec3d(20, 64, 0), 64.0);
        assertTrue(openState.linked());
        assertEquals("PIRATE_PING", openState.rxValue().asString());

        ReceiveState privState = WirelessTransceiverRegistry.resolveReceive(
                "minecraft:overworld", "SECRET", 42, rxPrivate, new Vec3d(20, 64, 5), 64.0);
        assertFalse(privState.linked());

        List<SniffedSignal> sniffed = WirelessTransceiverRegistry.sniffActiveTransmitters(
                "minecraft:overworld", new Vec3d(10, 64, 0), 64.0);
        assertEquals(1, sniffed.size());
        assertTrue(sniffed.getFirst().isOpenBand());
        assertEquals("OPEN", sniffed.getFirst().networkKey());
        assertEquals(42, sniffed.getFirst().channel());
    }

    @Test
    void interdimensionalRadioRelayBridgesOverworldAndNetherAndNotifiesOnUnload() {
        NodeAddr owAddr = NodeAddr.of(new GridPos(10, 70, 10), 0);
        NodeAddr netherAddr = NodeAddr.of(new GridPos(-50, 40, 80), 0);
        AtomicInteger netherNotified = new AtomicInteger();

        WirelessTransceiverRegistry.registerOrUpdateInterdim(
                "minecraft:the_nether", "BASE-CORE", 7, netherAddr, new Vec3d(-50, 40, 80),
                false, List.of(), netherNotified::incrementAndGet);

        List<Runnable> callbacks = WirelessTransceiverRegistry.registerOrUpdateInterdim(
                "minecraft:overworld", "BASE-CORE", 7, owAddr, new Vec3d(10, 70, 10),
                true, List.of(WireValue.ofNumber(99.5), WireValue.ofString("FUEL_OK"),
                        WireValue.ofVector(new Vec3d(1, 2, 3)), WireValue.ofNumber(1)),
                null);
        callbacks.forEach(Runnable::run);
        assertEquals(1, netherNotified.get());

        InterdimReceiveState rx = WirelessTransceiverRegistry.resolveInterdimReceive(
                "minecraft:the_nether", "BASE-CORE", 7, netherAddr);
        assertTrue(rx.linked());
        assertTrue(rx.crossDim());
        assertEquals("minecraft:overworld", rx.partnerDim());
        assertEquals(0.95, rx.signalStrength(), 1e-6);
        assertEquals(99.5, rx.rxChannels().get(0).asNumber(), 1e-6);
        assertEquals("FUEL_OK", rx.rxChannels().get(1).asString());
        assertEquals(new Vec3d(1, 2, 3), rx.rxChannels().get(2).asVector());
        assertEquals(1.0, rx.rxChannels().get(3).asNumber(), 1e-6);

        // Open-band key is strictly disallowed on interdimensional relays
        assertEquals(InterdimReceiveState.UNLINKED, WirelessTransceiverRegistry.resolveInterdimReceive(
                "minecraft:the_nether", WirelessTransceiverRegistry.OPEN_BAND_KEY, 7, netherAddr));

        // Unloading Overworld notifies Nether partner and breaks link cleanly
        WirelessTransceiverRegistry.clearDimension("minecraft:overworld");
        assertEquals(2, netherNotified.get());
        assertFalse(WirelessTransceiverRegistry.resolveInterdimReceive(
                "minecraft:the_nether", "BASE-CORE", 7, netherAddr).linked());
    }

    @Test
    void multiplexedRadioMastTransfersAll8TypedChannelsWithRangeAttenuationAndSniffing() {
        NodeAddr txMast = NodeAddr.of(new GridPos(0, 80, 0), 0);
        NodeAddr rxMast = NodeAddr.of(new GridPos(128, 80, 0), 0);

        List<WireValue> bundle = List.of(
                WireValue.ofNumber(10),
                WireValue.ofString("ALT"),
                WireValue.ofVector(new Vec3d(3, 4, 5)),
                WireValue.ofNumber(40),
                WireValue.ofNumber(50),
                WireValue.ofString("OK"),
                WireValue.ofNumber(70),
                WireValue.ofNumber(80)
        );
        WirelessTransceiverRegistry.registerOrUpdateMux(
                "minecraft:overworld", "FLEET", 3, txMast, new Vec3d(0, 80, 0), 256.0, true, bundle, null);
        WirelessTransceiverRegistry.registerOrUpdateMux(
                "minecraft:overworld", "FLEET", 3, rxMast, new Vec3d(128, 80, 0), 256.0, false, List.of(), null);

        MuxReceiveState rx = WirelessTransceiverRegistry.resolveMuxReceive(
                "minecraft:overworld", "FLEET", 3, rxMast, new Vec3d(128, 80, 0), 256.0);
        assertTrue(rx.linked());
        assertEquals(0.5, rx.signalStrength(), 1e-4);
        assertEquals(8, rx.rxChannels().size());
        assertEquals(10.0, rx.rxChannels().get(0).asNumber(), 1e-6);
        assertEquals("ALT", rx.rxChannels().get(1).asString());
        assertEquals(new Vec3d(3, 4, 5), rx.rxChannels().get(2).asVector());
        assertEquals("OK", rx.rxChannels().get(5).asString());
        assertEquals(80.0, rx.rxChannels().get(7).asNumber(), 1e-6);

        // Beyond 256m max range drops link
        MuxReceiveState farRx = WirelessTransceiverRegistry.resolveMuxReceive(
                "minecraft:overworld", "FLEET", 3, rxMast, new Vec3d(300, 80, 0), 256.0);
        assertFalse(farRx.linked());

        // Spectrum sniffer picks up active multiplexed mast
        List<SniffedSignal> hits = WirelessTransceiverRegistry.sniffActiveTransmitters(
                "minecraft:overworld", new Vec3d(32, 80, 0), 160.0);
        assertEquals(1, hits.size());
        assertEquals("FLEET[MUX]", hits.getFirst().networkKey());
    }
}
