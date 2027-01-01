package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.tool.RadialWheelMath;
import com.exotria.createbrasswire.core.tool.ToolgunGestureState;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToolgunCoreTest {

    @Test
    void toolgunModeDeserializesSafelyMigratesLegacyUtilitiesAndCycles() {
        assertEquals(ToolgunMode.WIRE, ToolgunMode.byNameOrDefault("wire"));
        assertEquals(ToolgunMode.CHIP_PLACER, ToolgunMode.byNameOrDefault("chip_placer"));
        assertEquals(ToolgunMode.CONFIGURE, ToolgunMode.byNameOrDefault("CONFIGURE"));
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.byNameOrDefault("utility"));
        assertEquals(ToolgunMode.CONFIGURE, ToolgunMode.byNameOrDefault("  configure "));

        // Legacy top-level utility modes migrate cleanly to UTILITY + matching sub-mode
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.byNameOrDefault("trace"));
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.byNameOrDefault("conceal"));
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.byNameOrDefault("tidy"));
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.byNameOrDefault("copy_paste"));
        assertEquals(ToolgunUtilitySubMode.TRACE, ToolgunMode.legacyUtilitySubMode("trace"));
        assertEquals(ToolgunUtilitySubMode.CONCEAL, ToolgunMode.legacyUtilitySubMode("conceal"));
        assertEquals(ToolgunUtilitySubMode.TIDY, ToolgunMode.legacyUtilitySubMode("tidy"));
        assertEquals(ToolgunUtilitySubMode.COPY_PASTE, ToolgunMode.legacyUtilitySubMode("copy_paste"));
        assertNull(ToolgunMode.legacyUtilitySubMode("wire"));

        // Backwards-compatible fallback for missing or unknown modes
        assertEquals(ToolgunMode.WIRE, ToolgunMode.byNameOrDefault(null));
        assertEquals(ToolgunMode.WIRE, ToolgunMode.byNameOrDefault(""));
        assertEquals(ToolgunMode.WIRE, ToolgunMode.byNameOrDefault("future_mode_v99"));

        assertEquals(4, ToolgunMode.wheelModes().size());
        assertEquals(6, ToolgunMode.WheelSlot.ordered().size());
        assertTrue(ToolgunMode.WheelSlot.CHIP_BROWSER.isActionSlot());
        assertTrue(ToolgunMode.WheelSlot.SETTINGS.isActionSlot());
        assertFalse(ToolgunMode.WheelSlot.WIRE.isActionSlot());

        assertEquals(ToolgunMode.CHIP_PLACER, ToolgunMode.WIRE.step(1));
        assertEquals(ToolgunMode.CONFIGURE, ToolgunMode.CHIP_PLACER.step(1));
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.CONFIGURE.step(1));
        assertEquals(ToolgunMode.WIRE, ToolgunMode.UTILITY.step(1));
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.WIRE.step(-1));
    }

    @Test
    void radialWheelPicksSectorsAndRespectsDeadzone() {
        assertEquals(-1, RadialWheelMath.pickSector(0.0, 0.0, 18.0, 6));
        assertEquals(-1, RadialWheelMath.pickSector(10.0, 10.0, 18.0, 6));
        assertEquals(-1, RadialWheelMath.pickSector(Double.NaN, 30.0, 18.0, 6));
        assertEquals(-1, RadialWheelMath.pickSector(30.0, 0.0, 18.0, 0));

        // 6-sector wheel round-trip for every sector
        for (int n = 2; n <= 8; n++) {
            for (int i = 0; i < n; i++) {
                double[] pt = RadialWheelMath.sectorLabelPoint(100.0, 200.0, 60.0, i, n);
                assertEquals(i, RadialWheelMath.pickSector(pt[0] - 100.0, pt[1] - 200.0, 16.0, n),
                        "Round-trip failed for n=" + n + " sector=" + i);
            }
        }
    }

    @Test
    void gestureStateOpensWheelOnShortPressAndLeavesLongPressUnused() {
        ToolgunGestureState gesture = new ToolgunGestureState(220L);
        assertEquals(ToolgunGestureState.Phase.IDLE, gesture.phase());
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(1000L, false));

        // Short press: press then release before threshold -> opens radial wheel
        assertTrue(gesture.beginPress(1000L));
        assertFalse(gesture.beginPress(1050L));
        assertEquals(ToolgunGestureState.Phase.PRESSING, gesture.phase());
        assertEquals(0.5f, gesture.holdProgress(1110L), 0.001f);
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(1100L, true));
        assertEquals(ToolgunGestureState.Outcome.OPEN_RADIAL_WHEEL, gesture.update(1150L, false));
        assertEquals(ToolgunGestureState.Phase.IDLE, gesture.phase());

        // Long press: holding past threshold fires LONG_PRESS_UNUSED and waits cleanly for release
        assertTrue(gesture.beginPress(2000L));
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(2219L, true));
        assertEquals(ToolgunGestureState.Outcome.LONG_PRESS_UNUSED, gesture.update(2220L, true));
        assertEquals(ToolgunGestureState.Phase.LONG_HELD, gesture.phase());
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(2300L, true));
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(2400L, false));
        assertEquals(ToolgunGestureState.Phase.IDLE, gesture.phase());

        // Cancel aborts cleanly
        assertTrue(gesture.beginPress(3000L));
        gesture.cancel();
        assertEquals(ToolgunGestureState.Phase.IDLE, gesture.phase());
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(3050L, false));
    }
}
