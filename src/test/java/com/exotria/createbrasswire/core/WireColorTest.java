package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WireColorTest {

    @Test
    void decodesNativeVectorRgbWithClamping() {
        assertEquals(0xFF8000, WireColor.decodeRgb(WireValue.ofVector(255, 128, 0), 0));
        assertEquals(0x00FF10, WireColor.decodeRgb(WireValue.ofVector(-50, 999, 16.4), 0));
        assertEquals(0x000000, WireColor.decodeRgb(WireValue.ZERO_VECTOR, 0xFFFFFF));
    }

    @Test
    void decodes24BitHexNumberBackwardsCompatibly() {
        assertEquals(0xD9A441, WireColor.decodeRgb(WireValue.ofNumber(0xD9A441), 0));
        assertEquals(0x22D3EE, WireColor.decodeRgb(WireValue.ofNumber(0xFF22D3EE), 0));
        assertEquals(0x000000, WireColor.decodeRgb(WireValue.ZERO, 0x4ADE80));
    }

    @Test
    void decodesHexAndNamedStringsWithSafeFallback() {
        assertEquals(0xFF4500, WireColor.decodeRgb(WireValue.ofString("#FF4500"), 0));
        assertEquals(0x00AAFF, WireColor.decodeRgb(WireValue.ofString("0x00aaff"), 0));
        assertEquals(0x112233, WireColor.decodeRgb(WireValue.ofString("112233"), 0));
        assertEquals(0xFF8800, WireColor.decodeRgb(WireValue.ofString("#f80"), 0));
        assertEquals(0xEF4444, WireColor.decodeRgb(WireValue.ofString("crimson"), 0));
        assertEquals(0xD9A441, WireColor.decodeRgb(WireValue.ofString("BRASS"), 0));

        // Invalid or empty strings fall back cleanly
        assertEquals(0x4ADE80, WireColor.decodeRgb(WireValue.ofString("not-a-color"), 0x4ADE80));
        assertEquals(0x4ADE80, WireColor.decodeRgb(WireValue.EMPTY_STRING, 0x4ADE80));
        assertEquals(0x4ADE80, WireColor.decodeRgb(null, 0x4ADE80));
    }

    @Test
    void formatsHexConsistently() {
        assertEquals("#004ADE", WireColor.formatHex(0x004ADE));
        assertEquals("#FFFFFF", WireColor.formatHex(0xFFFFFFFF));
    }

    @Test
    void resolvesLampLightLevelAcrossActiveAndLightModes() {
        // Nothing wired -> OFF
        assertEquals(0, WireColor.resolveLampLightLevel(false, false, false, 15.0));
        // Active alone -> 15 when truthy, 0 when falsy
        assertEquals(15, WireColor.resolveLampLightLevel(true, true, false, 0.0));
        assertEquals(0, WireColor.resolveLampLightLevel(true, false, false, 15.0));
        // Light alone -> clamped 0..15
        assertEquals(9, WireColor.resolveLampLightLevel(false, false, true, 8.6));
        assertEquals(15, WireColor.resolveLampLightLevel(false, false, true, 99.0));
        assertEquals(0, WireColor.resolveLampLightLevel(false, false, true, -5.0));
        assertEquals(0, WireColor.resolveLampLightLevel(false, false, true, Double.NaN));
        // Active=0 overrides Light=15
        assertEquals(0, WireColor.resolveLampLightLevel(true, false, true, 15.0));
        // Active=1 + Light=7 -> 7
        assertEquals(7, WireColor.resolveLampLightLevel(true, true, true, 7.0));
    }
}
