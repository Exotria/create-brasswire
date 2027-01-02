package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.physics.PhaseBlockLogic;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PhaseBlockLogicTest {

    @Test
    void solidAndInvertTruthTable() {
        assertTrue(PhaseBlockLogic.resolveSolid(true, false));
        assertFalse(PhaseBlockLogic.resolveSolid(false, false));
        assertFalse(PhaseBlockLogic.resolveSolid(true, true));
        assertTrue(PhaseBlockLogic.resolveSolid(false, true));
    }

    @Test
    void lightUpdatesRateLimitedToTwoHzAndClamped() {
        assertEquals(0, PhaseBlockLogic.clampLight(-5.0));
        assertEquals(15, PhaseBlockLogic.clampLight(99.0));
        assertEquals(7, PhaseBlockLogic.clampLight(7.2));

        assertTrue(PhaseBlockLogic.canApplyLightChange(0, 12, 100L, -100L));
        assertFalse(PhaseBlockLogic.canApplyLightChange(12, 12, 120L, 100L));
        assertFalse(PhaseBlockLogic.canApplyLightChange(12, 4, 105L, 100L), "Must throttle updates faster than 10 ticks (2 Hz)");
        assertTrue(PhaseBlockLogic.canApplyLightChange(12, 4, 110L, 100L));
    }

    @Test
    void colorParsingHandlesHexNamesVectorsAndPaletteIndices() {
        assertEquals(0xFF8800, PhaseBlockLogic.parseColorRgb(WireValue.ofString("#ff8800"), 0));
        assertEquals(0x34D399, PhaseBlockLogic.parseColorRgb(WireValue.ofString("emerald"), 0));
        assertEquals(0xFF0080, PhaseBlockLogic.parseColorRgb(WireValue.ofVector(new Vec3d(255, 0, 128)), 0));
        assertEquals(0xFF00FF, PhaseBlockLogic.parseColorRgb(WireValue.ofVector(new Vec3d(1.0, 0.0, 1.0)), 0));
        assertEquals(0xF59E0B, PhaseBlockLogic.parseColorRgb(WireValue.ofNumber(1.0), 0));
        assertEquals(0x123456, PhaseBlockLogic.parseColorRgb(WireValue.ofNumber(0x123456), 0));
    }

    @Test
    void mimicSafetyRejectsSelfAndAir() {
        assertFalse(PhaseBlockLogic.isAllowedMimicId("create_brasswire:phase_block"));
        assertFalse(PhaseBlockLogic.isAllowedMimicId("minecraft:air"));
        assertTrue(PhaseBlockLogic.isAllowedMimicId("minecraft:stone_bricks"));
        assertTrue(PhaseBlockLogic.isAllowedMimicId("create:brass_casing"));
    }
}
