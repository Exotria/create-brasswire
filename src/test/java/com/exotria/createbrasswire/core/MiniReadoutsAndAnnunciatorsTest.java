package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.readout.MiniReadoutMath;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MiniReadoutsAndAnnunciatorsTest {

    @Test
    void mini3DigitFormatsRangesNegativesAndNonFiniteValues() {
        assertEquals("0", MiniReadoutMath.formatMini3Digit(0.0));
        assertEquals("0", MiniReadoutMath.formatMini3Digit(-0.0));
        assertEquals("1.2", MiniReadoutMath.formatMini3Digit(1.24));
        assertEquals("10", MiniReadoutMath.formatMini3Digit(9.96));
        assertEquals("42", MiniReadoutMath.formatMini3Digit(42.3));
        assertEquals("999", MiniReadoutMath.formatMini3Digit(999.4));
        assertEquals("1k", MiniReadoutMath.formatMini3Digit(1000.0));
        assertEquals("12k", MiniReadoutMath.formatMini3Digit(12340.0));
        assertEquals("99k", MiniReadoutMath.formatMini3Digit(250000.0));
        assertEquals("2M", MiniReadoutMath.formatMini3Digit(2100000.0));
        assertEquals("+HI", MiniReadoutMath.formatMini3Digit(1e12));
        assertEquals("-9", MiniReadoutMath.formatMini3Digit(-8.9));
        assertEquals("-99", MiniReadoutMath.formatMini3Digit(-99.2));
        assertEquals("-1k", MiniReadoutMath.formatMini3Digit(-500.0));
        assertEquals("-LO", MiniReadoutMath.formatMini3Digit(-50000.0));
        assertEquals("ERR", MiniReadoutMath.formatMini3Digit(Double.NaN));
        assertEquals("+HI", MiniReadoutMath.formatMini3Digit(Double.POSITIVE_INFINITY));
        assertEquals("-LO", MiniReadoutMath.formatMini3Digit(Double.NEGATIVE_INFINITY));
    }

    @Test
    void dialNormalizationAngleAndQuantizationStayBounded() {
        assertEquals(0.0, MiniReadoutMath.normalize01(-10.0, 0.0, 100.0));
        assertEquals(0.5, MiniReadoutMath.normalize01(50.0, 0.0, 100.0));
        assertEquals(1.0, MiniReadoutMath.normalize01(200.0, 0.0, 100.0));
        assertEquals(0.5, MiniReadoutMath.normalize01(50.0, 100.0, 0.0)); // inverted range swapped cleanly

        assertEquals(-135.0f, MiniReadoutMath.dialAngleDeg(0.0), 0.01f);
        assertEquals(0.0f, MiniReadoutMath.dialAngleDeg(0.5), 0.01f);
        assertEquals(135.0f, MiniReadoutMath.dialAngleDeg(1.0), 0.01f);

        assertEquals(0, MiniReadoutMath.quantizeDialStep(0.0));
        assertEquals(MiniReadoutMath.DIAL_QUANT_STEPS, MiniReadoutMath.quantizeDialStep(1.0));
        assertEquals(MiniReadoutMath.DIAL_QUANT_STEPS / 2, MiniReadoutMath.quantizeDialStep(0.5));
    }

    @Test
    void bargraphSegmentsAndRampCoverFullRange() {
        assertEquals(0, MiniReadoutMath.bargraphSegments(0.0));
        assertEquals(1, MiniReadoutMath.bargraphSegments(0.02));
        assertEquals(4, MiniReadoutMath.bargraphSegments(0.5));
        assertEquals(8, MiniReadoutMath.bargraphSegments(1.0));

        assertEquals(0x22C55E, MiniReadoutMath.bargraphSegmentColor(0, 8));
        assertEquals(0x22C55E, MiniReadoutMath.bargraphSegmentColor(4, 8));
        assertEquals(0xF59E0B, MiniReadoutMath.bargraphSegmentColor(5, 8));
        assertEquals(0xEF4444, MiniReadoutMath.bargraphSegmentColor(7, 8));
    }

    @Test
    void scopeBufferRollsSamplesAndCompactsToMaxLength() {
        MiniReadoutMath.ScopeBuffer buf = new MiniReadoutMath.ScopeBuffer();
        assertEquals(0, buf.count());

        for (int i = 0; i < 24; i++) {
            buf.push(i / 23.0);
        }
        assertEquals(MiniReadoutMath.SCOPE_SAMPLES, buf.count());
        byte[] snap = buf.snapshotBytes();
        assertEquals(MiniReadoutMath.SCOPE_SAMPLES, snap.length);
        assertEquals(100, snap[snap.length - 1]);
        assertFalse(buf.differsFrom(snap));

        MiniReadoutMath.ScopeBuffer copy = new MiniReadoutMath.ScopeBuffer();
        copy.loadBytes(snap);
        assertFalse(copy.differsFrom(snap));
        copy.push(0.0);
        assertTrue(copy.differsFrom(snap));
        assertEquals(0.0f, MiniReadoutMath.decodeScopeSample((byte) 0), 1e-4f);
        assertEquals(1.0f, MiniReadoutMath.decodeScopeSample((byte) 100), 1e-4f);
    }

    @Test
    void annunciatorStateAndChimeParamsBehaveCorrectly() {
        assertEquals(MiniReadoutMath.AnnunciatorState.OFF,
                MiniReadoutMath.evaluateAnnunciatorState(false, true, false));
        assertEquals(MiniReadoutMath.AnnunciatorState.STEADY,
                MiniReadoutMath.evaluateAnnunciatorState(true, false, false));
        assertEquals(MiniReadoutMath.AnnunciatorState.FLASHING,
                MiniReadoutMath.evaluateAnnunciatorState(true, true, false));
        assertEquals(MiniReadoutMath.AnnunciatorState.STEADY,
                MiniReadoutMath.evaluateAnnunciatorState(true, true, true));

        assertEquals(MiniReadoutMath.ChimeStyle.CHIME, MiniReadoutMath.ChimeStyle.fromNumber(0));
        assertEquals(MiniReadoutMath.ChimeStyle.BELL, MiniReadoutMath.ChimeStyle.fromNumber(1));
        assertEquals(MiniReadoutMath.ChimeStyle.ALERT, MiniReadoutMath.ChimeStyle.fromNumber(2));
        assertEquals(MiniReadoutMath.ChimeStyle.PING, MiniReadoutMath.ChimeStyle.fromNumber(3));
        assertEquals(MiniReadoutMath.ChimeStyle.CHIME, MiniReadoutMath.ChimeStyle.fromNumber(Double.NaN));

        assertEquals(0.5f, MiniReadoutMath.clampPitch(0.1), 1e-4f);
        assertEquals(2.0f, MiniReadoutMath.clampPitch(5.0), 1e-4f);
        assertEquals(0.0f, MiniReadoutMath.clampVolume(-1.0), 1e-4f);
        assertEquals(1.5f, MiniReadoutMath.clampVolume(3.0), 1e-4f);
    }

    @Test
    void catalogAndStatePolicyCoverAllSixReadoutAndAnnunciatorModules() {
        String[] ids = {
                "chip:mini_digits",
                "chip:micro_dial",
                "chip:micro_bargraph",
                "chip:micro_scope",
                "chip:annunciator_lamp",
                "chip:annunciator_chime"
        };
        for (String id : ids) {
            assertTrue(ChipCatalog.contains(id), "Missing catalog entry: " + id);
            ChipCatalogEntry entry = ChipCatalog.getOrDefault(id);
            assertFalse(entry.spriteKey().isEmpty(), "Empty sprite key for " + id);
        }

        assertFalse(ChipStatePolicy.isReadoutStateful("", Map.of()));
        assertTrue(ChipStatePolicy.isReadoutStateful("RPM", Map.of()));
        assertTrue(ChipStatePolicy.isReadoutStateful("", Map.of("Max", WireValue.ofNumber(200))));
    }
}
