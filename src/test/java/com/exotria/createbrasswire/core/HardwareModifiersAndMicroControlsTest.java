package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import com.exotria.createbrasswire.core.analog.AnalogDragSessionMath;
import com.exotria.createbrasswire.core.analog.AnalogDragSessionMath.AudioTickKind;
import com.exotria.createbrasswire.core.analog.AnalogDragSessionMath.DragStepResult;
import com.exotria.createbrasswire.core.analog.ControlHardwareModifiers;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HardwareModifiersAndMicroControlsTest {

    @Test
    void modifiersSanitizeCycleDetentsAndMatchKeys() {
        assertTrue(ControlHardwareModifiers.NONE.isDefault());
        ControlHardwareModifiers clamped = new ControlHardwareModifiers(true, false, 2, true, "  Keycard Alpha  ");
        assertEquals(3, clamped.throttleDetents());
        assertEquals("Keycard Alpha", clamped.lockKey());
        assertFalse(clamped.isDefault());
        assertFalse(clamped.forButton().throttleDetents() != 0);

        ControlHardwareModifiers hi = new ControlHardwareModifiers(false, false, 99, false, "");
        assertEquals(9, hi.throttleDetents());
        assertEquals("Tripwire Hook", hi.displayKeyHint());

        assertEquals(3, ControlHardwareModifiers.nextThrottleDetentsPreset(0));
        assertEquals(5, ControlHardwareModifiers.nextThrottleDetentsPreset(3));
        assertEquals(7, ControlHardwareModifiers.nextThrottleDetentsPreset(5));
        assertEquals(9, ControlHardwareModifiers.nextThrottleDetentsPreset(7));
        assertEquals(0, ControlHardwareModifiers.nextThrottleDetentsPreset(9));

        // Blank lockKey accepts Tripwire Hook only
        ControlHardwareModifiers blankKey = new ControlHardwareModifiers(false, false, 0, true, "");
        assertTrue(blankKey.matchesKey("minecraft:tripwire_hook", "", true));
        assertFalse(blankKey.matchesKey("minecraft:stick", "", false));

        // Custom lockKey matches renamed item, full ID, or short item ID
        assertTrue(clamped.matchesKey("minecraft:paper", "keycard alpha", false));
        assertFalse(clamped.matchesKey("minecraft:tripwire_hook", "", true));
        ControlHardwareModifiers itemKey = new ControlHardwareModifiers(false, false, 0, true, "brass_ingot");
        assertTrue(itemKey.matchesKey("create:brass_ingot", "", false));
        assertFalse(itemKey.matchesKey("minecraft:iron_ingot", "", false));
    }

    @Test
    void detentPositionsComputeAndDeduplicateCenterProperly() {
        assertEquals(0, ControlHardwareModifiers.computeDetentPositions(false, 0).length);
        assertArrayEquals(new double[]{0.5}, ControlHardwareModifiers.computeDetentPositions(true, 0), 1e-9);
        assertArrayEquals(new double[]{0.5}, ControlHardwareModifiers.computeDetentPositions(true, 3), 1e-9);
        assertArrayEquals(new double[]{0.25, 0.5, 0.75}, ControlHardwareModifiers.computeDetentPositions(false, 5), 1e-9);
        assertArrayEquals(new double[]{0.25, 0.5, 0.75}, ControlHardwareModifiers.computeDetentPositions(true, 5), 1e-9);
        assertArrayEquals(new double[]{1.0 / 3.0, 0.5, 2.0 / 3.0}, ControlHardwareModifiers.computeDetentPositions(true, 4), 1e-9);
    }

    @Test
    void multiNotchThrottleDetentsCaptureHoldAndBreakOut() {
        AnalogControlSpec spec = AnalogControlSpec.defaultLever();
        AnalogDragSessionMath session = new AnalogDragSessionMath(spec, 0.0, 100.0, 5);
        assertArrayEquals(new double[]{0.25, 0.5, 0.75}, session.detentNorms(), 1e-9);

        // Move up 26px (+0.26 norm) -> captures 0.25 notch
        DragStepResult r1 = session.applyMouseDelta(0.0, -26.0, false);
        assertTrue(session.isInAnyDetent());
        assertFalse(session.isInCenterDetent());
        assertEquals(0.25, r1.value(), 1e-9);
        assertEquals(AudioTickKind.DETENT_SNAP, r1.audioTick());

        // Wiggle +4px (< 5.5px breakout) -> stays locked at 0.25
        DragStepResult hold = session.applyMouseDelta(0.0, -4.0, false);
        assertTrue(session.isInAnyDetent());
        assertEquals(0.25, hold.value(), 1e-9);
        assertFalse(hold.valueChanged());

        // Break out of 0.25 notch (+2px -> accumulator 0.06 >= 0.055 breakout -> rawNorm 0.255)
        DragStepResult breakLow = session.applyMouseDelta(0.0, -2.0, false);
        assertFalse(session.isInAnyDetent());
        assertEquals(0.255, breakLow.value(), 1e-9);

        // Climb from 0.255 straight into 0.50 center detent
        DragStepResult toCenter = session.applyMouseDelta(0.0, -25.0, false);
        assertTrue(session.isInAnyDetent());
        assertTrue(session.isInCenterDetent());
        assertEquals(0.50, toCenter.value(), 1e-9);
        assertEquals(AudioTickKind.DETENT_SNAP, toCenter.audioTick());

        // Break out of center detent (+6px -> accumulator 0.06 >= 0.055 -> rawNorm 0.505)
        DragStepResult breakCenter = session.applyMouseDelta(0.0, -6.0, false);
        assertFalse(session.isInAnyDetent());
        assertEquals(0.505, breakCenter.value(), 1e-9);

        // Climb from 0.505 into 0.75 notch
        DragStepResult toHigh = session.applyMouseDelta(0.0, -25.0, false);
        assertTrue(session.isInAnyDetent());
        assertFalse(session.isInCenterDetent());
        assertEquals(0.75, toHigh.value(), 1e-9);
        assertEquals(AudioTickKind.DETENT_SNAP, toHigh.audioTick());
    }

    @Test
    void microControlsAreCatalogedAsTier1WireGateModules() {
        for (String id : new String[]{"chip:micro_slider", "chip:micro_lever", "chip:micro_rotary"}) {
            ChipCatalogEntry entry = ChipCatalog.byIdOrNull(id);
            assertNotNull(entry, "Missing catalog entry: " + id);
            assertEquals(ChipTier.TIER_1, entry.tier());
            assertTrue(entry.isWireGateBoardChip());
        }
        assertEquals("Wire Button", ChipCatalog.getOrDefault("chip:button").displayName());
    }

    @Test
    void chipStatePolicyDetectsHardwareModifierAndAnalogChanges() {
        // Button: default 6-arg & 7-arg match
        assertFalse(ChipStatePolicy.isButtonStateful("", false, 10, 1.0, 0.0, 0xE11D48, ControlHardwareModifiers.NONE));
        assertTrue(ChipStatePolicy.isButtonStateful("", false, 10, 1.0, 0.0, 0xE11D48,
                new ControlHardwareModifiers(true, false, 0, false, "")));
        assertTrue(ChipStatePolicy.isButtonStateful("", false, 10, 1.0, 0.0, 0xE11D48,
                new ControlHardwareModifiers(false, false, 0, true, "")));

        AnalogControlSpec def = AnalogControlSpec.defaultSlider();
        assertFalse(ChipStatePolicy.isAnalogControlStateful(def, def, 0.0, ControlHardwareModifiers.NONE));
        assertTrue(ChipStatePolicy.isAnalogControlStateful(def, def, 0.5, ControlHardwareModifiers.NONE));
        assertTrue(ChipStatePolicy.isAnalogControlStateful(
                def.withUserConfig(0.0, 10.0, 0.0, 0.0, false, ""), def, 0.0, ControlHardwareModifiers.NONE));
        assertTrue(ChipStatePolicy.isAnalogControlStateful(
                def.withUserConfig(0.0, 1.0, 0.0, 0.0, false, "Trim"), def, 0.0, ControlHardwareModifiers.NONE));
        assertTrue(ChipStatePolicy.isAnalogControlStateful(
                def, def, 0.0, new ControlHardwareModifiers(false, true, 0, false, "")));
    }
}
