package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WireScreenLayoutTest {

    @Test
    void singleValueAndTextOverrideFormatCleanly() {
        WireScreenLayout.ScreenSnapshot numSnap = WireScreenLayout.compute(
                WireScreenLayout.ScreenMode.SINGLE_VALUE,
                WireScreenLayout.PhosphorTheme.CYAN,
                "ALTITUDE",
                "meters", "", "", "",
                1, 0, 100,
                WireValue.ofNumber(142.84), WireValue.ZERO, WireValue.ZERO, WireValue.ZERO,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertEquals("ALTITUDE", numSnap.header());
        assertEquals("142.8", numSnap.line1());
        assertEquals("meters", numSnap.line2());
        assertEquals(WireScreenLayout.PhosphorTheme.CYAN.primaryRgb(), numSnap.accentRgb());

        WireScreenLayout.ScreenSnapshot textSnap = WireScreenLayout.compute(
                WireScreenLayout.ScreenMode.SINGLE_VALUE,
                WireScreenLayout.PhosphorTheme.AMBER,
                "STATUS",
                "", "", "", "",
                2, 0, 100,
                WireValue.ofNumber(0), WireValue.ZERO, WireValue.ZERO, WireValue.ZERO,
                WireValue.ofString("§cALERT\nOVERHEAT"), true, true, WireValue.ofNumber(0xFF2233)
        );
        assertEquals("ALERT OVERHEAT", textSnap.line1());
        assertEquals(0xFF2233, textSnap.accentRgb());
        WireScreenLayout.ScreenSnapshot blankHeader = WireScreenLayout.compute(
                WireScreenLayout.ScreenMode.SINGLE_VALUE,
                WireScreenLayout.PhosphorTheme.AMBER,
                "",
                "", "", "", "",
                1, 0, 100,
                WireValue.ofNumber(42.0), WireValue.ZERO, WireValue.ZERO, WireValue.ZERO,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertEquals("", blankHeader.header());
        assertEquals("42.0", blankHeader.line1());
    }

    @Test
    void quadTelemetryFormatsNumbersAndVectors() {
        WireScreenLayout.ScreenSnapshot snap = WireScreenLayout.compute(
                WireScreenLayout.ScreenMode.QUAD_TELEMETRY,
                WireScreenLayout.PhosphorTheme.GREEN,
                "FLIGHT",
                "ALT", "SPD", "HDG", "POS",
                1, 0, 100,
                WireValue.ofNumber(120.5),
                WireValue.ofNumber(18.2),
                WireValue.ofNumber(270.0),
                WireValue.ofVector(new Vec3d(10.0, 64.0, -20.0)),
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertEquals("ALT: 120.5", snap.line1());
        assertEquals("SPD: 18.2", snap.line2());
        assertEquals("HDG: 270.0", snap.line3());
        assertEquals("POS: 10.0,64.0,-20.0", snap.line4());
    }

    @Test
    void analogBarClampsSafelyAndHandlesDegenerateRange() {
        assertEquals(0.5, WireScreenLayout.computeBarFraction(50, 0, 100), 1e-6);
        assertEquals(0.0, WireScreenLayout.computeBarFraction(-20, 0, 100), 1e-6);
        assertEquals(1.0, WireScreenLayout.computeBarFraction(250, 0, 100), 1e-6);
        assertEquals(1.0, WireScreenLayout.computeBarFraction(10, 10, 10), 1e-6);
        assertEquals(0.0, WireScreenLayout.computeBarFraction(9.9, 10, 10), 1e-6);
        assertEquals(0.0, WireScreenLayout.computeBarFraction(Double.NaN, 0, 100), 1e-6);

        WireScreenLayout.ScreenSnapshot bar = WireScreenLayout.compute(
                WireScreenLayout.ScreenMode.ANALOG_BAR,
                WireScreenLayout.PhosphorTheme.AMBER,
                "THROTTLE",
                "Engine 1", "", "", "",
                0, 0, 15,
                WireValue.ofNumber(12), WireValue.ZERO, WireValue.ZERO, WireValue.ZERO,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertEquals("12", bar.line1());
        assertEquals("80%", bar.line2());
        assertEquals(0.8, bar.barFraction(), 1e-6);
    }

    @Test
    void visuallyEqualsSuppressesSubPixelJitterSyncs() {
        WireScreenLayout.ScreenSnapshot a = new WireScreenLayout.ScreenSnapshot("H", "50", "50%", "", "", 0.500, 0xFBBF24);
        WireScreenLayout.ScreenSnapshot b = new WireScreenLayout.ScreenSnapshot("H", "50", "50%", "", "", 0.502, 0xFBBF24);
        WireScreenLayout.ScreenSnapshot c = new WireScreenLayout.ScreenSnapshot("H", "50", "51%", "", "", 0.510, 0xFBBF24);
        assertTrue(a.visuallyEquals(b));
        assertFalse(a.visuallyEquals(c));
    }

    @Test
    void sanitizeStripsControlCharsAndTruncates() {
        String dirty = "§a§lHello\u0007World\t123456789012345678901234567890";
        String clean = WireScreenLayout.sanitize(dirty, 16);
        assertEquals("HelloWorld 12345", clean);
    }
}
