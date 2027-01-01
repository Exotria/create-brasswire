package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.tool.OscilloscopeBuffer;
import com.exotria.createbrasswire.core.tool.ToolgunReachMath;
import com.exotria.createbrasswire.core.tool.ToolgunScreenView;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolgunScreenAndLensTest {

    @Test
    void screenViewsGateOscilloscopeBehindPrecisionLens() {
        assertEquals(ToolgunScreenView.DIAGNOSTICS, ToolgunScreenView.byNameOrDefault("diagnostics"));
        assertEquals(ToolgunScreenView.MAGAZINE, ToolgunScreenView.byNameOrDefault("MAGAZINE"));
        assertEquals(ToolgunScreenView.TELEMETRY, ToolgunScreenView.byNameOrDefault("telemetry"));
        assertEquals(ToolgunScreenView.OSCILLOSCOPE, ToolgunScreenView.byNameOrDefault("oscilloscope"));
        assertEquals(ToolgunScreenView.DIAGNOSTICS, ToolgunScreenView.byNameOrDefault("unknown_v99"));

        // Without Precision Lens, Oscilloscope resolves safely back to Diagnostics and is skipped when cycling
        assertEquals(ToolgunScreenView.DIAGNOSTICS, ToolgunScreenView.OSCILLOSCOPE.resolveAvailable(false));
        assertEquals(ToolgunScreenView.MAGAZINE, ToolgunScreenView.DIAGNOSTICS.step(1, false));
        assertEquals(ToolgunScreenView.TELEMETRY, ToolgunScreenView.MAGAZINE.step(1, false));
        assertEquals(ToolgunScreenView.DIAGNOSTICS, ToolgunScreenView.TELEMETRY.step(1, false));

        // With Precision Lens, Oscilloscope is unlocked and included in cycling
        assertEquals(ToolgunScreenView.OSCILLOSCOPE, ToolgunScreenView.OSCILLOSCOPE.resolveAvailable(true));
        assertEquals(ToolgunScreenView.OSCILLOSCOPE, ToolgunScreenView.TELEMETRY.step(1, true));
        assertEquals(ToolgunScreenView.DIAGNOSTICS, ToolgunScreenView.OSCILLOSCOPE.step(1, true));
    }

    @Test
    void oscilloscopeRingBufferNormalizesAndWrapsCleanly() {
        OscilloscopeBuffer buf = new OscilloscopeBuffer();
        assertTrue(buf.isEmpty());

        // Flat signal normalizes to 0.5
        buf.push(42.0);
        buf.push(42.0);
        float[] flat = new float[2];
        assertEquals(2, buf.copyNormalized(flat));
        assertEquals(0.5f, flat[0], 1e-5f);
        assertEquals(0.5f, flat[1], 1e-5f);

        // Overflow beyond capacity keeps latest CAPACITY samples
        buf.clear();
        for (int i = 0; i < OscilloscopeBuffer.CAPACITY + 10; i++) {
            buf.push(i);
        }
        assertFalse(buf.isEmpty());
        assertEquals(OscilloscopeBuffer.CAPACITY, buf.size());
        assertEquals(10.0, buf.min(), 1e-6);
        assertEquals(OscilloscopeBuffer.CAPACITY + 9.0, buf.max(), 1e-6);
        assertEquals(OscilloscopeBuffer.CAPACITY + 9.0, buf.latest(), 1e-6);

        float[] norm = new float[OscilloscopeBuffer.CAPACITY];
        assertEquals(OscilloscopeBuffer.CAPACITY, buf.copyNormalized(norm));
        assertEquals(0.0f, norm[0], 1e-5f);
        assertEquals(1.0f, norm[OscilloscopeBuffer.CAPACITY - 1], 1e-5f);

        // NaN sanitizes safely to 0.0
        buf.clear();
        buf.push(Double.NaN);
        assertEquals(0.0, buf.latest(), 1e-6);
    }

    @Test
    void precisionLensDoublesReachAndComputesCompassBearings() {
        assertEquals(10.0, ToolgunReachMath.effectiveToolReach(10.0, false), 1e-6);
        assertEquals(20.0, ToolgunReachMath.effectiveToolReach(10.0, true), 1e-6);
        assertEquals(ToolgunReachMath.MAX_TOOL_REACH, ToolgunReachMath.effectiveToolReach(50.0, true), 1e-6);

        assertEquals(32.0, ToolgunReachMath.effectiveWireLength(32.0, false), 1e-6);
        assertEquals(64.0, ToolgunReachMath.effectiveWireLength(32.0, true), 1e-6);

        assertEquals("N", ToolgunReachMath.compassBearing(0, -10));
        assertEquals("E", ToolgunReachMath.compassBearing(10, 0));
        assertEquals("S", ToolgunReachMath.compassBearing(0, 10));
        assertEquals("W", ToolgunReachMath.compassBearing(-10, 0));
        assertEquals("NE", ToolgunReachMath.compassBearing(5, -5));
        assertEquals("HERE", ToolgunReachMath.compassBearing(0, 0));
    }
}
