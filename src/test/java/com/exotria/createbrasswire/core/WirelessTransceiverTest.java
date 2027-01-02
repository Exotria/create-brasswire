package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry.ReceiveState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link WirelessTransceiverRegistry} and {@code chip:wireless_transceiver}.
 */
class WirelessTransceiverTest {

    @AfterEach
    void tearDown() {
        WirelessTransceiverRegistry.clearAll();
    }

    @Test
    void keyedPrivateBusTransfersTypedValuesAndNotifiesPeers() {
        String dim = "minecraft:overworld";
        NodeAddr tx = NodeAddr.of(0, 64, 0, 0);
        NodeAddr rx = NodeAddr.of(32, 64, 0, 1);

        AtomicInteger rxNotified = new AtomicInteger();
        WirelessTransceiverRegistry.registerOrUpdate(
                dim, "Airship-1", 4, rx, new Vec3d(32, 64, 0), 64.0,
                false, WireValue.ZERO, rxNotified::incrementAndGet
        );

        List<Runnable> callbacks = WirelessTransceiverRegistry.registerOrUpdate(
                dim, "Airship-1", 4, tx, new Vec3d(0, 64, 0), 64.0,
                true, WireValue.ofVector(1.5, -2.0, 3.25), () -> {}
        );
        callbacks.forEach(Runnable::run);
        assertEquals(1, rxNotified.get());

        ReceiveState state = WirelessTransceiverRegistry.resolveReceive(
                dim, "Airship-1", 4, rx, new Vec3d(32, 64, 0), 64.0);
        assertTrue(state.linked());
        assertEquals(0.5, state.signalStrength(), 1e-6);
        assertEquals(WireValue.ofVector(1.5, -2.0, 3.25), state.rxValue());

        // Different key or channel stays isolated (private by default)
        assertFalse(WirelessTransceiverRegistry.resolveReceive(
                dim, "Airship-2", 4, rx, new Vec3d(32, 64, 0), 64.0).linked());
        assertFalse(WirelessTransceiverRegistry.resolveReceive(
                dim, "Airship-1", 5, rx, new Vec3d(32, 64, 0), 64.0).linked());
        assertFalse(WirelessTransceiverRegistry.resolveReceive(
                dim, "", 4, rx, new Vec3d(32, 64, 0), 64.0).linked());
    }

    @Test
    void symmetricRangeLimitAndUnregisterCleanup() {
        String dim = "minecraft:overworld";
        NodeAddr a = NodeAddr.of(0, 64, 0, 0);
        NodeAddr b = NodeAddr.of(50, 64, 0, 0);

        WirelessTransceiverRegistry.registerOrUpdate(
                dim, "Dock", 0, a, new Vec3d(0, 64, 0), 32.0,
                true, WireValue.ofString("OPEN_BAY"), () -> {});
        WirelessTransceiverRegistry.registerOrUpdate(
                dim, "Dock", 0, b, new Vec3d(50, 64, 0), 128.0,
                false, WireValue.ZERO, () -> {});

        // Out of A's 32m range even though B has 128m range -> unlinked
        assertFalse(WirelessTransceiverRegistry.resolveReceive(
                dim, "Dock", 0, b, new Vec3d(50, 64, 0), 128.0).linked());

        // Increase A's range to 100m -> linked with 0.5 signal strength
        WirelessTransceiverRegistry.registerOrUpdate(
                dim, "Dock", 0, a, new Vec3d(0, 64, 0), 100.0,
                true, WireValue.ofString("OPEN_BAY"), () -> {});
        ReceiveState linked = WirelessTransceiverRegistry.resolveReceive(
                dim, "Dock", 0, b, new Vec3d(50, 64, 0), 128.0);
        assertTrue(linked.linked());
        assertEquals(0.5, linked.signalStrength(), 1e-6);
        assertEquals("OPEN_BAY", linked.rxValue().asString());

        // Unregister A -> B cleanly drops link
        WirelessTransceiverRegistry.unregister(dim, "Dock", 0, a);
        assertFalse(WirelessTransceiverRegistry.resolveReceive(
                dim, "Dock", 0, b, new Vec3d(50, 64, 0), 128.0).linked());
    }

    @Test
    void catalogRegistersWirelessTransceiverAsTier2() {
        var entry = ChipCatalog.byIdOrNull("chip:wireless_transceiver");
        assertNotNull(entry);
        assertEquals(ChipTier.TIER_2, entry.tier());
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("wireless_transceiver", ""));
    }
}
