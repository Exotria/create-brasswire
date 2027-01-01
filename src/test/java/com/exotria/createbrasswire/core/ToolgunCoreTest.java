package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.tool.RadialWheelMath;
import com.exotria.createbrasswire.core.tool.ToolgunGestureState;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToolgunCoreTest {

    @Test
    void toolgunModeDeserializesSafelyAndCycles() {
        assertEquals(ToolgunMode.WIRE, ToolgunMode.byNameOrDefault("wire"));
        assertEquals(ToolgunMode.CHIP_PLACER, ToolgunMode.byNameOrDefault("chip_placer"));
        assertEquals(ToolgunMode.CONFIGURE, ToolgunMode.byNameOrDefault("CONFIGURE"));
        assertEquals(ToolgunMode.TRACE, ToolgunMode.byNameOrDefault("trace"));
        assertEquals(ToolgunMode.CONCEAL, ToolgunMode.byNameOrDefault("conceal"));
        assertEquals(ToolgunMode.TIDY, ToolgunMode.byNameOrDefault("tidy"));
        assertEquals(ToolgunMode.COPY_PASTE, ToolgunMode.byNameOrDefault("copy_paste"));
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.byNameOrDefault("utility"));
        assertEquals(ToolgunMode.CONFIGURE, ToolgunMode.byNameOrDefault("  configure "));
        // Backwards-compatible fallback for missing or unknown modes
        assertEquals(ToolgunMode.WIRE, ToolgunMode.byNameOrDefault(null));
        assertEquals(ToolgunMode.WIRE, ToolgunMode.byNameOrDefault(""));
        assertEquals(ToolgunMode.WIRE, ToolgunMode.byNameOrDefault("future_mode_v99"));

        assertEquals(ToolgunMode.CHIP_PLACER, ToolgunMode.WIRE.step(1));
        assertEquals(ToolgunMode.CONFIGURE, ToolgunMode.CHIP_PLACER.step(1));
        assertEquals(ToolgunMode.TRACE, ToolgunMode.CONFIGURE.step(1));
        assertEquals(ToolgunMode.CONCEAL, ToolgunMode.TRACE.step(1));
        assertEquals(ToolgunMode.TIDY, ToolgunMode.CONCEAL.step(1));
        assertEquals(ToolgunMode.COPY_PASTE, ToolgunMode.TIDY.step(1));
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.COPY_PASTE.step(1));
        assertEquals(ToolgunMode.WIRE, ToolgunMode.UTILITY.step(1));
        assertEquals(ToolgunMode.UTILITY, ToolgunMode.WIRE.step(-1));
    }

    @Test
    void radialWheelPicksSectorsAndRespectsDeadzone() {
        // Inside inner deadzone returns -1
        assertEquals(-1, RadialWheelMath.pickSector(0.0, 0.0, 18.0, 4));
        assertEquals(-1, RadialWheelMath.pickSector(10.0, 10.0, 18.0, 4));
        assertEquals(-1, RadialWheelMath.pickSector(Double.NaN, 30.0, 18.0, 4));
        assertEquals(-1, RadialWheelMath.pickSector(30.0, 0.0, 18.0, 0));

        // 2-sector wheel: top half (-Y) = 0, bottom half (+Y) = 1
        assertEquals(0, RadialWheelMath.pickSector(0.0, -40.0, 18.0, 2));
        assertEquals(0, RadialWheelMath.pickSector(25.0, -25.0, 18.0, 2));
        assertEquals(1, RadialWheelMath.pickSector(0.0, 40.0, 18.0, 2));
        assertEquals(1, RadialWheelMath.pickSector(-25.0, 25.0, 18.0, 2));

        // 4-sector wheel: 0=Up, 1=Right, 2=Down, 3=Left
        assertEquals(0, RadialWheelMath.pickSector(0.0, -50.0, 16.0, 4));
        assertEquals(1, RadialWheelMath.pickSector(50.0, 0.0, 16.0, 4));
        assertEquals(2, RadialWheelMath.pickSector(0.0, 50.0, 16.0, 4));
        assertEquals(3, RadialWheelMath.pickSector(-50.0, 0.0, 16.0, 4));

        // Label placement matches pickSector round-trip for N = 2..8
        for (int n = 2; n <= 8; n++) {
            for (int i = 0; i < n; i++) {
                double[] pt = RadialWheelMath.sectorLabelPoint(100.0, 200.0, 60.0, i, n);
                assertEquals(i, RadialWheelMath.pickSector(pt[0] - 100.0, pt[1] - 200.0, 16.0, n),
                        "Round-trip failed for n=" + n + " sector=" + i);
            }
        }
    }

    @Test
    void gestureStateSeparatesQuickTapFromHoldAndRelease() {
        ToolgunGestureState gesture = new ToolgunGestureState(180L);
        assertEquals(ToolgunGestureState.Phase.IDLE, gesture.phase());
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(1000L, false));

        // Quick-tap: press then release before threshold
        assertTrue(gesture.beginPress(1000L));
        assertFalse(gesture.beginPress(1050L)); // duplicate press while active ignored
        assertEquals(ToolgunGestureState.Phase.PRESSING, gesture.phase());
        assertEquals(0.5f, gesture.holdProgress(1090L), 0.001f);
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(1100L, true));
        assertEquals(ToolgunGestureState.Outcome.QUICK_TAP, gesture.update(1120L, false));
        assertEquals(ToolgunGestureState.Phase.IDLE, gesture.phase());

        // Hold: press and stay down past threshold -> open wheel -> release commits
        assertTrue(gesture.beginPress(2000L));
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(2179L, true));
        assertEquals(ToolgunGestureState.Outcome.OPEN_RADIAL_WHEEL, gesture.update(2180L, true));
        assertEquals(ToolgunGestureState.Phase.WHEEL_OPEN, gesture.phase());
        assertEquals(0.0f, gesture.holdProgress(2250L), 0.001f);
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(2300L, true));
        assertEquals(ToolgunGestureState.Outcome.COMMIT_WHEEL, gesture.update(2400L, false));
        assertEquals(ToolgunGestureState.Phase.IDLE, gesture.phase());

        // Cancel aborts cleanly from either PRESSING or WHEEL_OPEN
        assertTrue(gesture.beginPress(3000L));
        assertEquals(ToolgunGestureState.Outcome.OPEN_RADIAL_WHEEL, gesture.update(3200L, true));
        gesture.cancel();
        assertEquals(ToolgunGestureState.Phase.IDLE, gesture.phase());
        assertEquals(ToolgunGestureState.Outcome.NONE, gesture.update(3250L, false));
    }
}
