package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

    @Test
    void defaultScreenThemeIsCrispWhite() {
        assertEquals(WireScreenLayout.PhosphorTheme.WHITE, WireScreenLayout.PhosphorTheme.byName(null));
        assertEquals(WireScreenLayout.PhosphorTheme.WHITE, WireScreenLayout.PhosphorTheme.byName(""));
        assertEquals(WireScreenLayout.PhosphorTheme.WHITE.primaryRgb(), WireScreenLayout.ScreenSnapshot.EMPTY.accentRgb());

        WireScreenLayout.ScreenSnapshot snap = WireScreenLayout.compute(
                WireScreenLayout.ScreenMode.SINGLE_VALUE,
                null,
                "", "", "", "", "",
                2, 0, 100,
                WireValue.ofNumber(67.0), WireValue.ZERO, WireValue.ZERO, WireValue.ZERO,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertEquals(WireScreenLayout.PhosphorTheme.WHITE.primaryRgb(), snap.accentRgb());
    }

    @Test
    void tautSagIsDefaultAndAlwaysStraightAcrossAllSpans() {
        assertEquals(0.0f, com.exotria.createbrasswire.core.port.WireCurveMath.DEFAULT_SAG, 1e-6f);

        // Taut (0.0) must always produce 1 straight segment and zero bend, including on floor jumpers and long spans
        assertEquals(1, com.exotria.createbrasswire.core.port.WireCurveMath.chooseSegmentSubdivisions(0.3, 0.0f, 4.0, true, false));
        assertEquals(1, com.exotria.createbrasswire.core.port.WireCurveMath.chooseSegmentSubdivisions(5.0, 0.0f, 4.0, false, false));
        assertEquals(0.0, com.exotria.createbrasswire.core.port.WireCurveMath.computeVerticalBend(0.3, 0.0f, true), 1e-9);
        assertEquals(0.0, com.exotria.createbrasswire.core.port.WireCurveMath.computeVerticalBend(0.3, 0.0f, false), 1e-9);
        assertEquals(0.0, com.exotria.createbrasswire.core.port.WireCurveMath.computeVerticalBend(5.0, 0.0f, false), 1e-9);

        // Slight (0.45) and Normal Catenary (1.0) must produce clearly distinct non-zero bends
        double slightWall = com.exotria.createbrasswire.core.port.WireCurveMath.computeVerticalBend(1.0, 0.45f, false);
        double normalWall = com.exotria.createbrasswire.core.port.WireCurveMath.computeVerticalBend(1.0, 1.0f, false);
        assertTrue(slightWall > 0.0 && normalWall > slightWall * 2.0);
        assertTrue(com.exotria.createbrasswire.core.port.WireCurveMath.chooseSegmentSubdivisions(1.0, 0.45f, 4.0, false, false) > 1);

        double slightFloor = com.exotria.createbrasswire.core.port.WireCurveMath.computeVerticalBend(0.3, 0.45f, true);
        double normalFloor = com.exotria.createbrasswire.core.port.WireCurveMath.computeVerticalBend(0.3, 1.0f, true);
        assertTrue(slightFloor < 0.0 && normalFloor < slightFloor * 2.0);
        assertEquals(6, com.exotria.createbrasswire.core.port.WireCurveMath.chooseSegmentSubdivisions(0.3, 1.0f, 4.0, true, false));
    }

    @Test
    void legacyPortMigrationAndChannelParsing() {
        assertEquals("In_1", WireScreenLayout.migrateLegacyPortId("ValA"));
        assertEquals("In_2", WireScreenLayout.migrateLegacyPortId("ValB"));
        assertEquals("In_3", WireScreenLayout.migrateLegacyPortId("ValC"));
        assertEquals("In_4", WireScreenLayout.migrateLegacyPortId("ValD"));
        assertEquals("Text", WireScreenLayout.migrateLegacyPortId("Text"));
        assertEquals("In_12", WireScreenLayout.migrateLegacyPortId("In_12"));

        assertEquals(1, WireScreenLayout.parseInputChannelIndex("ValA"));
        assertEquals(4, WireScreenLayout.parseInputChannelIndex("ValD"));
        assertEquals(16, WireScreenLayout.parseInputChannelIndex("In_16"));
        assertEquals(-1, WireScreenLayout.parseInputChannelIndex("In_17"));
        assertEquals(-1, WireScreenLayout.parseInputChannelIndex("Text"));
    }

    @Test
    void progressiveSixteenInputPortsRevealAndAliasLabels() {
        WireScreenLayout.ScreenConfig base = WireScreenLayout.ScreenConfig.DEFAULT;
        var p0 = WireScreenLayout.buildPorts(base, java.util.Set.of(), java.util.Set.of());
        assertEquals(18, p0.size()); // In_1..In_16 + Text + Color
        long simple0 = p0.stream().filter(p -> p.id().startsWith("In_") && !p.advanced()).count();
        assertEquals(4, simple0);

        var p4 = WireScreenLayout.buildPorts(base, java.util.Set.of("In_4"), java.util.Set.of());
        long simple4 = p4.stream().filter(p -> p.id().startsWith("In_") && !p.advanced()).count();
        assertEquals(5, simple4);

        var p15 = WireScreenLayout.buildPorts(base, java.util.Set.of("In_15"), java.util.Set.of());
        long simple15 = p15.stream().filter(p -> p.id().startsWith("In_") && !p.advanced()).count();
        assertEquals(16, simple15);

        WireScreenLayout.ScreenConfig multi = new WireScreenLayout.ScreenConfig(
                WireScreenLayout.ScreenMode.MULTI_GRID, WireScreenLayout.PhosphorTheme.CYAN, "",
                java.util.List.of("RPM", "SU", "", "", "", "Temp"),
                1, 0, 100, true, java.util.List.of(),
                true, 8, 6, WireScreenLayout.DisplayScaleMode.SCALE_UP,
                "", 0.0, 0, false, 75.0, 90.0, false
        );
        var pMulti = WireScreenLayout.buildPorts(multi, java.util.Set.of(), java.util.Set.of());
        long simpleMulti = pMulti.stream().filter(p -> p.id().startsWith("In_") && !p.advanced()).count();
        assertEquals(8, simpleMulti);
        assertEquals("In_1 [RPM]", pMulti.get(0).displayName());
        assertEquals("In_6 [Temp]", pMulti.get(5).displayName());
    }

    @Test
    void autoModeAdaptsAndAutoBindUnloadedFlagsWork() {
        assertEquals(WireScreenLayout.ScreenMode.SINGLE_VALUE, WireScreenLayout.resolveAutoMode(0));
        assertEquals(WireScreenLayout.ScreenMode.SINGLE_VALUE, WireScreenLayout.resolveAutoMode(1));
        assertEquals(WireScreenLayout.ScreenMode.DUAL_VALUE, WireScreenLayout.resolveAutoMode(2));
        assertEquals(WireScreenLayout.ScreenMode.QUAD_TELEMETRY, WireScreenLayout.resolveAutoMode(3));
        assertEquals(WireScreenLayout.ScreenMode.QUAD_TELEMETRY, WireScreenLayout.resolveAutoMode(4));
        assertEquals(WireScreenLayout.ScreenMode.MULTI_GRID, WireScreenLayout.resolveAutoMode(5));
        assertEquals(WireScreenLayout.ScreenMode.MULTI_GRID, WireScreenLayout.resolveAutoMode(16));

        WireValue[] vals = new WireValue[16];
        boolean[] mask = new boolean[16];
        String[] autoLabels = new String[16];
        for (int i = 0; i < 6; i++) {
            vals[i] = WireValue.ofNumber((i + 1) * 10);
            mask[i] = true;
            autoLabels[i] = "P" + (i + 1);
        }
        WireScreenLayout.ScreenSnapshot autoSnap = WireScreenLayout.compute(
                WireScreenLayout.ScreenConfig.DEFAULT, vals, mask, autoLabels, "Reactor", true, false,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertEquals(WireScreenLayout.ScreenMode.MULTI_GRID, autoSnap.resolvedMode());
        assertEquals("Reactor", autoSnap.header());
        assertTrue(autoSnap.autoBound());
        assertFalse(autoSnap.staleUnloaded());
        assertEquals(6, autoSnap.gridLines().size());
        assertEquals("P1: 10.00", autoSnap.gridLines().get(0));
        assertEquals("P6: 60.00", autoSnap.gridLines().get(5));

        WireScreenLayout.ScreenSnapshot unloadedSnap = WireScreenLayout.compute(
                WireScreenLayout.ScreenConfig.DEFAULT, vals, mask, autoLabels, "Reactor", true, true,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertTrue(unloadedSnap.staleUnloaded());
        assertFalse(autoSnap.visuallyEquals(unloadedSnap));
        int dimmedRed = WireScreenLayout.desaturateForUnloaded(0xFF0000);
        assertNotEquals(0xFF0000, dimmedRed);
        assertTrue(((dimmedRed >> 16) & 0xFF) < 0xFF);
        assertTrue((dimmedRed & 0xFF) > 0);
    }

    @Test
    void customFormatsQuantizationAndThresholdColoringWork() {
        assertEquals("50.0%", WireScreenLayout.formatValue(WireValue.ofNumber(0.5), 2, 0.0, "0.0%"));
        assertEquals("01:05", WireScreenLayout.formatValue(WireValue.ofNumber(65), 0, 0.0, "mm:ss"));
        assertEquals("-02:00", WireScreenLayout.formatValue(WireValue.ofNumber(-120), 0, 0.0, "mm:ss"));
        assertEquals("1:01:01", WireScreenLayout.formatValue(WireValue.ofNumber(3661), 0, 0.0, "mm:ss"));
        assertEquals("2.50k", WireScreenLayout.formatValue(WireValue.ofNumber(2500), 2, 0.0, "si"));
        assertEquals("1.50M", WireScreenLayout.formatValue(WireValue.ofNumber(1_500_000), 2, 0.0, "si"));
        assertEquals("0xFF", WireScreenLayout.formatValue(WireValue.ofNumber(255), 0, 0.0, "hex"));
        assertEquals("64.5 RPM", WireScreenLayout.formatValue(WireValue.ofNumber(64.48), 2, 0.0, "0.0 RPM"));
        assertEquals("120 SU", WireScreenLayout.formatValue(WireValue.ofNumber(120.2), 0, 0.0, "{v} SU"));
        assertEquals("12.5", WireScreenLayout.formatValue(WireValue.ofNumber(12.37), 1, 0.5, ""));

        assertEquals(12.5, WireScreenLayout.quantize(12.37, 0.5), 1e-9);
        assertEquals(0.0, WireScreenLayout.quantize(Double.NaN, 0.5), 1e-9);

        WireScreenLayout.ScreenConfig highThr = new WireScreenLayout.ScreenConfig(
                WireScreenLayout.ScreenMode.SINGLE_VALUE, WireScreenLayout.PhosphorTheme.GREEN, "",
                java.util.List.of(), 1, 0, 100, false, java.util.List.of(),
                true, 8, 6, WireScreenLayout.DisplayScaleMode.SCALE_UP,
                "", 0.0, 0, true, 75.0, 90.0, false
        );
        assertTrue(highThr.hasNonDefaultAdvancedSettings());
        assertEquals(WireScreenLayout.PhosphorTheme.GREEN.primaryRgb(),
                WireScreenLayout.resolveAccentColor(highThr, 50.0, false, WireValue.ZERO));
        assertEquals(WireScreenLayout.PhosphorTheme.AMBER.primaryRgb(),
                WireScreenLayout.resolveAccentColor(highThr, 80.0, false, WireValue.ZERO));
        assertEquals(WireScreenLayout.PhosphorTheme.RED.primaryRgb(),
                WireScreenLayout.resolveAccentColor(highThr, 95.0, false, WireValue.ZERO));

        WireScreenLayout.ScreenConfig lowThr = new WireScreenLayout.ScreenConfig(
                WireScreenLayout.ScreenMode.SINGLE_VALUE, WireScreenLayout.PhosphorTheme.GREEN, "",
                java.util.List.of(), 1, 0, 100, false, java.util.List.of(),
                true, 8, 6, WireScreenLayout.DisplayScaleMode.SCALE_UP,
                "", 0.0, 0, true, 25.0, 10.0, true
        );
        assertEquals(WireScreenLayout.PhosphorTheme.GREEN.primaryRgb(),
                WireScreenLayout.resolveAccentColor(lowThr, 50.0, false, WireValue.ZERO));
        assertEquals(WireScreenLayout.PhosphorTheme.AMBER.primaryRgb(),
                WireScreenLayout.resolveAccentColor(lowThr, 20.0, false, WireValue.ZERO));
        assertEquals(WireScreenLayout.PhosphorTheme.RED.primaryRgb(),
                WireScreenLayout.resolveAccentColor(lowThr, 5.0, false, WireValue.ZERO));
    }
}
