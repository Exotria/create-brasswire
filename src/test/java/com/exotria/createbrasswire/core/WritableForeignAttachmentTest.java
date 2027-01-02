package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.foreign.WritableForeignMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Zero-Mixin Writable Foreign {@code DataAttachment} math (Vanilla Crafter 9-bit
 * {@code DisableMask}, Vanilla Sign line sanitization, Create Rotational Speed Controller
 * {@code TargetRPM} clamping, and Create Nixie Tube text sanitization).
 */
class WritableForeignAttachmentTest {

    @Test
    void crafterDisableMaskEncodesDecodesAndClampsCleanly() {
        assertEquals(0, WritableForeignMath.clampCrafterDisableMask(-5));
        assertEquals(0, WritableForeignMath.clampCrafterDisableMask(Double.NaN));
        assertEquals(511, WritableForeignMath.clampCrafterDisableMask(9999));

        int mask = (1 << 0) | (1 << 4) | (1 << 8); // Diagonal corners + center disabled
        assertTrue(WritableForeignMath.isCrafterSlotDisabled(mask, 0));
        assertFalse(WritableForeignMath.isCrafterSlotDisabled(mask, 1));
        assertTrue(WritableForeignMath.isCrafterSlotDisabled(mask, 4));
        assertTrue(WritableForeignMath.isCrafterSlotDisabled(mask, 8));

        boolean[] slots = new boolean[9];
        slots[0] = true;
        slots[4] = true;
        slots[8] = true;
        assertEquals(mask, WritableForeignMath.encodeCrafterDisableMask(slots));
    }

    @Test
    void createSpeedControllerAndSignTextClampsWork() {
        assertEquals(256, WritableForeignMath.clampCreateSpeedControllerRpm(500.0));
        assertEquals(-256, WritableForeignMath.clampCreateSpeedControllerRpm(-999.0));
        assertEquals(-64, WritableForeignMath.clampCreateSpeedControllerRpm(-63.7));
        assertEquals(0, WritableForeignMath.clampCreateSpeedControllerRpm(Double.POSITIVE_INFINITY));

        String sign = WritableForeignMath.sanitizeSignLine("Line1\nLine2\r" + "X".repeat(80));
        assertFalse(sign.contains("\n"));
        assertFalse(sign.contains("\r"));
        assertEquals(WritableForeignMath.SIGN_MAX_LINE_LENGTH, sign.length());

        String nixie = WritableForeignMath.sanitizeNixieText("HELLO\nWORLD");
        assertEquals("HELLO WORLD", nixie);
    }
}
