package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.compat.ComputerInterfaceLogic;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for {@link ComputerInterfaceLogic} (Unified Computer Interface &
 * 16-color Bundled Bus Bridge).
 */
class ComputerInterfaceAndBundledBusTest {

    @Test
    void typedIoAndAliasResolutionWorkCleanly() {
        ComputerInterfaceLogic logic = new ComputerInterfaceLogic();
        logic.setInputAlias(0, "Altitude");
        logic.setOutputAlias(2, "Throttle");

        assertTrue(logic.updateWireInput(0, WireValue.ofNumber(128.5), 10L));
        assertFalse(logic.updateWireInput(0, WireValue.ofNumber(128.5), 11L));

        assertEquals(128.5, logic.readInput("In_1", 12L).asNumber(), 1e-6);
        assertEquals(128.5, logic.readInput("Altitude", 12L).asNumber(), 1e-6);
        assertEquals(128.5, logic.readInput("1", 12L).asNumber(), 1e-6);
        assertTrue(logic.isOnline(50L));
        assertFalse(logic.isOnline(200L));

        assertTrue(logic.writeOutput("Throttle", 0.75, 15L));
        assertEquals(0.75, logic.getOutput(2).asNumber(), 1e-6);

        assertTrue(logic.writeOutput("Out_4", "STATUS OK", 15L));
        assertEquals("STATUS OK", logic.getOutput(3).asString());
    }

    @Test
    void scriptSanitizationRejectsNanInfinityAndOversizedStrings() {
        assertEquals(0.0, ComputerInterfaceLogic.sanitizeScriptValue(Double.NaN).asNumber(), 1e-9);
        assertEquals(0.0, ComputerInterfaceLogic.sanitizeScriptValue(Double.POSITIVE_INFINITY).asNumber(), 1e-9);
        assertEquals(1.0, ComputerInterfaceLogic.sanitizeScriptValue(Boolean.TRUE).asNumber(), 1e-9);

        String huge = "A".repeat(400);
        String trimmed = ComputerInterfaceLogic.sanitizeScriptValue(huge).asString();
        assertEquals(ComputerInterfaceLogic.MAX_STRING_LEN, trimmed.length());

        Vec3d clamped = ComputerInterfaceLogic.sanitizeScriptValue(
                new Vec3d(Double.NaN, 5_000_000.0, -5_000_000.0)).asVector();
        assertEquals(0.0, clamped.x(), 1e-9);
        assertEquals(ComputerInterfaceLogic.MAX_VEC_COMPONENT, clamped.y(), 1e-9);
        assertEquals(-ComputerInterfaceLogic.MAX_VEC_COMPONENT, clamped.z(), 1e-9);
    }

    @Test
    void rateLimiterCapsWritesPerTickAndResetsNextTick() {
        ComputerInterfaceLogic logic = new ComputerInterfaceLogic();
        int accepted = 0;
        for (int i = 0; i < 40; i++) {
            if (logic.writeOutput("Out_1", i + 1, 100L)) {
                accepted++;
            }
        }
        assertEquals(ComputerInterfaceLogic.MAX_WRITES_PER_TICK, accepted);
        // Next server tick resets the budget cleanly
        assertTrue(logic.writeOutput("Out_1", 999.0, 101L));
        assertEquals(999.0, logic.getOutput(0).asNumber(), 1e-6);
    }

    @Test
    void bundledColorMaskCodecAndQueueBounding() {
        boolean[] channels = new boolean[16];
        channels[0] = true;   // white
        channels[14] = true;  // red
        int mask = ComputerInterfaceLogic.encodeBundledColorMask(channels);
        assertEquals((1 << 0) | (1 << 14), mask);
        assertTrue(ComputerInterfaceLogic.isBundledChannelHigh(mask, 0));
        assertTrue(ComputerInterfaceLogic.isBundledChannelHigh(mask, 14));
        assertFalse(ComputerInterfaceLogic.isBundledChannelHigh(mask, 3));
        assertEquals(14, ComputerInterfaceLogic.bundledColorIndex("red"));
        assertEquals(3, ComputerInterfaceLogic.bundledColorIndex("light_blue"));

        int cleared = ComputerInterfaceLogic.setBundledChannel(mask, 14, false);
        assertEquals(1, cleared);

        ComputerInterfaceLogic logic = new ComputerInterfaceLogic();
        assertTrue(logic.updateWireBundledInput(mask, 5L));
        assertEquals(mask, logic.bundledInputMask());
        assertTrue(logic.writeBundledOutput(0xBEEF, 6L));
        assertEquals(0xBEEF, logic.bundledOutputMask());

        // Event queue bounds cleanly to MAX_EVENT_QUEUE
        for (int i = 0; i < 100; i++) {
            logic.updateWireInput(1, WireValue.ofNumber(i), 10L + i);
        }
        assertEquals(ComputerInterfaceLogic.MAX_EVENT_QUEUE, logic.queuedEventCount());
        List<ComputerInterfaceLogic.InputChangeEvent> drained = logic.drainEvents();
        assertEquals(ComputerInterfaceLogic.MAX_EVENT_QUEUE, drained.size());
        assertEquals(0, logic.queuedEventCount());
    }
}
