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

    @Test
    void crtLayoutMapsWaveformsAndMatchesModelJson() throws Exception {
        // Virtual canvas & physical inner glass bounds are positive and proportional
        assertTrue(com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.innerWidthBlocks() > 0.25f);
        assertTrue(com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.innerHeightBlocks() > 0.18f);
        assertTrue(com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.scaleX() > 0.0f);
        assertTrue(com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.scaleY() > 0.0f);

        // Oscilloscope plot mapping stays strictly inside plot frame
        float x0 = com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.scopePointX(0, OscilloscopeBuffer.CAPACITY);
        float xEnd = com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.scopePointX(OscilloscopeBuffer.CAPACITY - 1, OscilloscopeBuffer.CAPACITY);
        assertTrue(x0 > com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.SCOPE_X);
        assertTrue(xEnd < com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.SCOPE_X + com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.SCOPE_W);
        assertTrue(xEnd > x0);

        float yLow = com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.scopePointY(0.0f);
        float yMid = com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.scopePointY(0.5f);
        float yHigh = com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.scopePointY(1.0f);
        assertTrue(yHigh < yMid && yMid < yLow);
        assertTrue(yHigh > com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.SCOPE_Y);
        assertTrue(yLow < com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.SCOPE_Y + com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.SCOPE_H);

        // Telemetry bar normalization handles 0, unit range, large values, and NaN safely
        assertEquals(0.0f, com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.telemetryBarFraction(Double.NaN), 1e-6f);
        assertEquals(0.0f, com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.telemetryBarFraction(0.0), 1e-6f);
        assertEquals(0.65f, com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.telemetryBarFraction(-0.65), 1e-5f);
        float big = com.exotria.createbrasswire.core.tool.ToolgunCrtLayout.telemetryBarFraction(256.0);
        assertTrue(big > 0.9f && big <= 1.0f);

        // Verify wiring_tool.json "top_crt_screen" stays synced with ToolgunCrtLayout constants
        java.nio.file.Path modelPath = java.nio.file.Path.of(
                "src/main/resources/assets/create_brasswire/models/item/wiring_tool.json");
        assertTrue(java.nio.file.Files.exists(modelPath), "wiring_tool.json should exist");
        String json = java.nio.file.Files.readString(modelPath);
        int idx = json.indexOf("\"top_crt_screen\"");
        assertTrue(idx > 0, "top_crt_screen element must exist in wiring_tool.json");
        String slice = json.substring(idx, Math.min(json.length(), idx + 320));
        assertTrue(slice.contains("[4.9, 10.3, 9.0]"), "from bounds must match ToolgunCrtLayout");
        assertTrue(slice.contains("[11.1, 14.7, 10.6]"), "to bounds must match ToolgunCrtLayout");
        assertTrue(slice.contains("-22.5"), "X tilt angle must match ToolgunCrtLayout");
    }
}
