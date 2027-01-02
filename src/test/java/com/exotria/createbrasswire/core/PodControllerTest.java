package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.seat.PodControllerLogic;
import com.exotria.createbrasswire.core.seat.PodControllerLogic.ShiftDismountGuard;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipCategory;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PodControllerTest {

    @Test
    void keyBitmaskAndAxesHandleCombinationsAndOpposites() {
        byte all = PodControllerLogic.packKeys(true, true, true, true, true, true);
        assertEquals(PodControllerLogic.MASK_ALL, all & 0xFF);
        assertTrue(PodControllerLogic.hasKey(all, PodControllerLogic.BIT_W));
        assertTrue(PodControllerLogic.hasKey(all, PodControllerLogic.BIT_S));
        assertTrue(PodControllerLogic.hasKey(all, PodControllerLogic.BIT_A));
        assertTrue(PodControllerLogic.hasKey(all, PodControllerLogic.BIT_D));
        assertTrue(PodControllerLogic.hasKey(all, PodControllerLogic.BIT_SPACE));
        assertTrue(PodControllerLogic.hasKey(all, PodControllerLogic.BIT_SHIFT));
        assertEquals(0.0, PodControllerLogic.throttleAxis(all), 1e-9);
        assertEquals(0.0, PodControllerLogic.steerAxis(all), 1e-9);

        byte fwdLeft = PodControllerLogic.packKeys(true, false, true, false, false, true);
        assertEquals(1.0, PodControllerLogic.throttleAxis(fwdLeft), 1e-9);
        assertEquals(-1.0, PodControllerLogic.steerAxis(fwdLeft), 1e-9);
        assertFalse(PodControllerLogic.hasKey(fwdLeft, PodControllerLogic.BIT_SPACE));
        assertTrue(PodControllerLogic.hasKey(fwdLeft, PodControllerLogic.BIT_SHIFT));

        byte backRight = PodControllerLogic.packKeys(false, true, false, true, true, false);
        assertEquals(-1.0, PodControllerLogic.throttleAxis(backRight), 1e-9);
        assertEquals(1.0, PodControllerLogic.steerAxis(backRight), 1e-9);
        assertTrue(PodControllerLogic.hasKey(backRight, PodControllerLogic.BIT_SPACE));
    }

    @Test
    void shiftDismountGuardBlocksSingleTapAndHoldAndAllowsDoubleTapWithinWindow() {
        ShiftDismountGuard guard = new ShiftDismountGuard();

        // First tap at tick 0 -> suppressed, hint shown, pilot still gets Shift
        var s0 = guard.step(true, 0L, true);
        assertTrue(s0.pilotShiftActive());
        assertFalse(s0.allowVanillaDismount());
        assertTrue(s0.showHint());

        // Hold for several ticks -> suppressed, no repeated hint
        var s1 = guard.step(true, 1L, true);
        assertTrue(s1.pilotShiftActive());
        assertFalse(s1.allowVanillaDismount());
        assertFalse(s1.showHint());

        // Release
        var rel = guard.step(false, 2L, true);
        assertFalse(rel.pilotShiftActive());
        assertFalse(rel.allowVanillaDismount());
        assertFalse(rel.showHint());

        // Second tap at tick 8 (exact window boundary) -> dismount allowed
        var s2 = guard.step(true, 8L, true);
        assertTrue(s2.pilotShiftActive());
        assertTrue(s2.allowVanillaDismount());
        assertFalse(s2.showHint());

        // Hold remains unlocked until release
        var s3 = guard.step(true, 9L, true);
        assertTrue(s3.allowVanillaDismount());

        // After release, tap at tick 20 starts a new guarded cycle
        guard.step(false, 10L, true);
        var s4 = guard.step(true, 20L, true);
        assertFalse(s4.allowVanillaDismount());
        assertTrue(s4.showHint());

        // Tap outside window (29 - 20 = 9 > 8) -> still guarded
        guard.step(false, 22L, true);
        var s5 = guard.step(true, 29L, true);
        assertFalse(s5.allowVanillaDismount());
        assertTrue(s5.showHint());

        // Protection disabled passes straight through
        var off = guard.step(true, 30L, false);
        assertTrue(off.pilotShiftActive());
        assertTrue(off.allowVanillaDismount());
        assertFalse(off.showHint());
    }

    @Test
    void ejectVelocityAndAimRangeAndLinkDistanceAreClampedSafely() {
        assertEquals(Vec3d.ZERO, PodControllerLogic.clampEjectVelocity(null));

        Vec3d small = new Vec3d(0.0, 1.2, 0.5);
        assertEquals(small, PodControllerLogic.clampEjectVelocity(small));

        Vec3d huge = PodControllerLogic.clampEjectVelocity(new Vec3d(30.0, 40.0, 0.0));
        assertEquals(PodControllerLogic.MAX_EJECT_SPEED, huge.length(), 1e-6);
        assertEquals(1.5, huge.x(), 1e-6);
        assertEquals(2.0, huge.y(), 1e-6);

        assertEquals(PodControllerLogic.DEFAULT_AIM_RANGE, PodControllerLogic.sanitizeAimRange(Double.NaN), 1e-9);
        assertEquals(PodControllerLogic.DEFAULT_AIM_RANGE, PodControllerLogic.sanitizeAimRange(Double.POSITIVE_INFINITY), 1e-9);
        assertEquals(PodControllerLogic.MIN_AIM_RANGE, PodControllerLogic.sanitizeAimRange(2.0), 1e-9);
        assertEquals(PodControllerLogic.MAX_AIM_RANGE, PodControllerLogic.sanitizeAimRange(500.0), 1e-9);
        assertEquals(42.5, PodControllerLogic.sanitizeAimRange(42.5), 1e-9);

        assertFalse(PodControllerLogic.isLinkOffsetWithinRange(null));
        assertFalse(PodControllerLogic.isLinkOffsetWithinRange(GridPos.ZERO));
        assertTrue(PodControllerLogic.isLinkOffsetWithinRange(new GridPos(64, 0, 0)));
        assertFalse(PodControllerLogic.isLinkOffsetWithinRange(new GridPos(65, 0, 0)));
        assertFalse(PodControllerLogic.isLinkOffsetWithinRange(new GridPos(46, 46, 0)));
    }

    @Test
    void catalogAndStatePolicyExposePodControllerCorrectly() {
        ChipCatalogEntry entry = ChipCatalog.byIdOrNull("chip:pod_controller");
        assertNotNull(entry, "chip:pod_controller must be registered in ChipCatalog");
        assertEquals(ChipCategory.BRIDGES_SENSORS, entry.category());
        assertEquals(ChipTier.TIER_2, entry.tier());
        assertEquals("pod_controller", entry.slotKindId());
        assertEquals("pod_linked", entry.spriteKey());
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("pod_controller", ""));

        assertFalse(ChipStatePolicy.isPodControllerStateful("", false, true, PodControllerLogic.DEFAULT_AIM_RANGE));
        assertTrue(ChipStatePolicy.isPodControllerStateful("Pilot", false, true, PodControllerLogic.DEFAULT_AIM_RANGE));
        assertTrue(ChipStatePolicy.isPodControllerStateful("", true, true, PodControllerLogic.DEFAULT_AIM_RANGE));
        assertTrue(ChipStatePolicy.isPodControllerStateful("", false, false, PodControllerLogic.DEFAULT_AIM_RANGE));
        assertTrue(ChipStatePolicy.isPodControllerStateful("", false, true, 32.0));
    }

    @Test
    void extendedMaskPacksMouseAndAuxKeysAndEvaluatesKeybindOverrideModes() {
        byte base = PodControllerLogic.packKeys(true, false, false, true, false, false);
        int ext = PodControllerLogic.packExtendedKeys(base, true, false, true, false, true, false);
        assertTrue(PodControllerLogic.hasExtendedKey(ext, PodControllerLogic.BIT_W));
        assertTrue(PodControllerLogic.hasExtendedKey(ext, PodControllerLogic.BIT_D));
        assertTrue(PodControllerLogic.hasExtendedKey(ext, PodControllerLogic.BIT_PRIMARY_CLICK));
        assertFalse(PodControllerLogic.hasExtendedKey(ext, PodControllerLogic.BIT_SECONDARY_CLICK));
        assertTrue(PodControllerLogic.hasExtendedKey(ext, PodControllerLogic.BIT_AUX_1));
        assertFalse(PodControllerLogic.hasExtendedKey(ext, PodControllerLogic.BIT_AUX_2));
        assertTrue(PodControllerLogic.hasExtendedKey(ext, PodControllerLogic.BIT_AUX_3));
        assertFalse(PodControllerLogic.hasExtendedKey(ext, PodControllerLogic.BIT_AUX_4));

        // SeatedKeybindMode: Auto only overrides when >=1 AuxKey is wired; ESC always releases
        assertFalse(PodControllerLogic.shouldOverrideKeybinds(PodControllerLogic.SeatedKeybindMode.AUTO, false, false));
        assertTrue(PodControllerLogic.shouldOverrideKeybinds(PodControllerLogic.SeatedKeybindMode.AUTO, true, false));
        assertFalse(PodControllerLogic.shouldOverrideKeybinds(PodControllerLogic.SeatedKeybindMode.AUTO, true, true));
        assertTrue(PodControllerLogic.shouldOverrideKeybinds(PodControllerLogic.SeatedKeybindMode.OVERRIDE, false, false));
        assertFalse(PodControllerLogic.shouldOverrideKeybinds(PodControllerLogic.SeatedKeybindMode.OVERRIDE, true, true));
        assertFalse(PodControllerLogic.shouldOverrideKeybinds(PodControllerLogic.SeatedKeybindMode.PASSTHROUGH, true, false));

        // AuxKey sanitization rejects ESC (256), Space (32), WASD, Shift
        assertEquals(PodControllerLogic.DEFAULT_AUX_KEY_1, PodControllerLogic.sanitizeAuxKeyCode(256, 0));
        assertEquals(PodControllerLogic.DEFAULT_AUX_KEY_2, PodControllerLogic.sanitizeAuxKeyCode(87, 1)); // W
        assertEquals(90, PodControllerLogic.sanitizeAuxKeyCode(90, 0)); // Z allowed
        assertEquals("R", PodControllerLogic.formatKeyName(PodControllerLogic.DEFAULT_AUX_KEY_1));
        assertEquals("F1", PodControllerLogic.formatKeyName(290));
        assertEquals("TAB", PodControllerLogic.formatKeyName(258));

        // Scroll delta clamping
        assertEquals(-12, PodControllerLogic.clampScrollDelta(-99));
        assertEquals(12, PodControllerLogic.clampScrollDelta(45));
        assertEquals(-1, PodControllerLogic.clampScrollDelta(-1));
    }
}
