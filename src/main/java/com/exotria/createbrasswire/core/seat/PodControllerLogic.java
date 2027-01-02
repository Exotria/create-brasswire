package com.exotria.createbrasswire.core.seat;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

/**
 * Pure-Java input packing, clamping, and Shift double-tap dismount guard for the Pod / Seat Controller.
 */
public final class PodControllerLogic {
    public static final int BIT_W = 1;
    public static final int BIT_S = 2;
    public static final int BIT_A = 4;
    public static final int BIT_D = 8;
    public static final int BIT_SPACE = 16;
    public static final int BIT_SHIFT = 32;
    public static final int MASK_ALL = 0x3F;

    // Extended cockpit inputs (seated mouse clicks + 4 configurable [Adv] AuxKeys)
    public static final int BIT_PRIMARY_CLICK = 1 << 6;
    public static final int BIT_SECONDARY_CLICK = 1 << 7;
    public static final int BIT_AUX_1 = 1 << 8;
    public static final int BIT_AUX_2 = 1 << 9;
    public static final int BIT_AUX_3 = 1 << 10;
    public static final int BIT_AUX_4 = 1 << 11;
    public static final int EXTENDED_MASK_ALL = 0x0FFF;

    public static final int AUX_KEY_COUNT = 4;
    public static final int MAX_SCROLL_DELTA = 12;

    // Default GLFW keycodes for AuxKey_1..4: R (82), F (70), G (71), V (86)
    public static final int DEFAULT_AUX_KEY_1 = 82;
    public static final int DEFAULT_AUX_KEY_2 = 70;
    public static final int DEFAULT_AUX_KEY_3 = 71;
    public static final int DEFAULT_AUX_KEY_4 = 86;

    /** Controls how a linked Pod Controller treats standard Minecraft/mod keybinds while seated. */
    public enum SeatedKeybindMode {
        /** Leaves normal keybinds untouched on casual seats; overrides automatically when >=1 AuxKey is wired. */
        AUTO(0),
        /** Always suppresses conflicting standard keybinds while seated (press [ESC] to release). */
        OVERRIDE(1),
        /** Never suppresses standard keybinds even when AuxKeys are wired. */
        PASSTHROUGH(2);

        private final int id;

        SeatedKeybindMode(int id) {
            this.id = id;
        }

        public int id() {
            return id;
        }

        public SeatedKeybindMode next() {
            SeatedKeybindMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static SeatedKeybindMode byId(int raw) {
            for (SeatedKeybindMode m : values()) {
                if (m.id == raw) {
                    return m;
                }
            }
            return AUTO;
        }
    }

    public static final double DEFAULT_AIM_RANGE = 64.0;
    public static final double MIN_AIM_RANGE = 16.0;
    public static final double MAX_AIM_RANGE = 128.0;

    public static final int MAX_LINK_DISTANCE = 64;
    public static final int DOUBLE_TAP_WINDOW_TICKS = 8;
    public static final double MAX_EJECT_SPEED = 2.5;

    private PodControllerLogic() {}

    /** Packs pilot movement booleans into a compact 6-bit mask. */
    public static byte packKeys(boolean w, boolean s, boolean a, boolean d, boolean space, boolean shift) {
        int mask = 0;
        if (w) mask |= BIT_W;
        if (s) mask |= BIT_S;
        if (a) mask |= BIT_A;
        if (d) mask |= BIT_D;
        if (space) mask |= BIT_SPACE;
        if (shift) mask |= BIT_SHIFT;
        return (byte) (mask & MASK_ALL);
    }

    /** Packs movement + seated mouse clicks + AuxKey_1..4 into a 12-bit extended mask. */
    public static int packExtendedKeys(
            byte baseMask,
            boolean primaryClick,
            boolean secondaryClick,
            boolean aux1,
            boolean aux2,
            boolean aux3,
            boolean aux4
    ) {
        int mask = baseMask & MASK_ALL;
        if (primaryClick) mask |= BIT_PRIMARY_CLICK;
        if (secondaryClick) mask |= BIT_SECONDARY_CLICK;
        if (aux1) mask |= BIT_AUX_1;
        if (aux2) mask |= BIT_AUX_2;
        if (aux3) mask |= BIT_AUX_3;
        if (aux4) mask |= BIT_AUX_4;
        return mask & EXTENDED_MASK_ALL;
    }

    /** Returns true if the given bit is set in {@code mask}. */
    public static boolean hasKey(byte mask, int bit) {
        return ((mask & MASK_ALL) & bit) != 0;
    }

    /** Returns true if the given bit is set in the extended 12-bit mask. */
    public static boolean hasExtendedKey(int extendedMask, int bit) {
        return ((extendedMask & EXTENDED_MASK_ALL) & bit) != 0;
    }

    public static int auxBit(int index) {
        return switch (index) {
            case 0 -> BIT_AUX_1;
            case 1 -> BIT_AUX_2;
            case 2 -> BIT_AUX_3;
            case 3 -> BIT_AUX_4;
            default -> 0;
        };
    }

    public static int[] defaultAuxKeyCodes() {
        return new int[]{DEFAULT_AUX_KEY_1, DEFAULT_AUX_KEY_2, DEFAULT_AUX_KEY_3, DEFAULT_AUX_KEY_4};
    }

    /**
     * Validates a GLFW keycode for an {@code AuxKey} slot. Rejects ESC ({@code 256}), movement keys
     * ({@code W/A/S/D/Space/Shift}), and invalid codes so pilots can never lock themselves out.
     */
    public static int sanitizeAuxKeyCode(int glfwCode, int slotIndex) {
        int fallback = defaultAuxKeyCodes()[Math.max(0, Math.min(AUX_KEY_COUNT - 1, slotIndex))];
        if (glfwCode < 32 || glfwCode > 348) {
            return fallback;
        }
        // Reject ESC (256), Space (32), W (87), A (65), S (83), D (68), LShift (340), RShift (344)
        if (glfwCode == 256 || glfwCode == 32 || glfwCode == 87 || glfwCode == 65
                || glfwCode == 83 || glfwCode == 68 || glfwCode == 340 || glfwCode == 344) {
            return fallback;
        }
        return glfwCode;
    }

    public static int[] sanitizeAuxKeyCodes(int[] raw) {
        int[] out = defaultAuxKeyCodes();
        if (raw != null) {
            int n = Math.min(AUX_KEY_COUNT, raw.length);
            for (int i = 0; i < n; i++) {
                out[i] = sanitizeAuxKeyCode(raw[i], i);
            }
        }
        return out;
    }

    /** Human-readable short key label for GLFW keycodes (pure-Java, no LWJGL imports). */
    public static String formatKeyName(int glfwCode) {
        if (glfwCode >= 65 && glfwCode <= 90) {
            return String.valueOf((char) glfwCode);
        }
        if (glfwCode >= 48 && glfwCode <= 57) {
            return String.valueOf((char) glfwCode);
        }
        if (glfwCode >= 290 && glfwCode <= 301) {
            return "F" + (glfwCode - 289);
        }
        return switch (glfwCode) {
            case 258 -> "TAB";
            case 341 -> "LCTRL";
            case 342 -> "LALT";
            case 345 -> "RCTRL";
            case 346 -> "RALT";
            case 257 -> "ENTER";
            case 259 -> "BKSP";
            case 45 -> "-";
            case 61 -> "=";
            case 91 -> "[";
            case 93 -> "]";
            case 96 -> "`";
            default -> "K" + glfwCode;
        };
    }

    /** Evaluates whether conflicting standard keybinds should be suppressed while seated. */
    public static boolean shouldOverrideKeybinds(
            SeatedKeybindMode mode,
            boolean anyAuxKeyWired,
            boolean escReleased
    ) {
        if (escReleased) {
            return false;
        }
        SeatedKeybindMode effective = mode == null ? SeatedKeybindMode.AUTO : mode;
        return switch (effective) {
            case AUTO -> anyAuxKeyWired;
            case OVERRIDE -> true;
            case PASSTHROUGH -> false;
        };
    }

    /** Clamps a signed per-tick scroll delta into {@code [-12, +12]}. */
    public static int clampScrollDelta(int raw) {
        return Math.max(-MAX_SCROLL_DELTA, Math.min(MAX_SCROLL_DELTA, raw));
    }

    /** Returns forward/back axis: +1 for W, -1 for S, 0 for neither or both. */
    public static double throttleAxis(byte mask) {
        boolean w = hasKey(mask, BIT_W);
        boolean s = hasKey(mask, BIT_S);
        if (w == s) {
            return 0.0;
        }
        return w ? 1.0 : -1.0;
    }

    /** Returns left/right axis: +1 for D, -1 for A, 0 for neither or both. */
    public static double steerAxis(byte mask) {
        boolean a = hasKey(mask, BIT_A);
        boolean d = hasKey(mask, BIT_D);
        if (a == d) {
            return 0.0;
        }
        return d ? 1.0 : -1.0;
    }

    /** Clamps aim raycast distance to safe bounds, falling back to default on NaN/Infinity. */
    public static double sanitizeAimRange(double raw) {
        if (!Double.isFinite(raw)) {
            return DEFAULT_AIM_RANGE;
        }
        double clean = WireValue.sanitize(raw);
        if (clean < MIN_AIM_RANGE) {
            return MIN_AIM_RANGE;
        }
        if (clean > MAX_AIM_RANGE) {
            return MAX_AIM_RANGE;
        }
        return clean;
    }

    /** Clamps an eject velocity vector's magnitude to {@link #MAX_EJECT_SPEED}. */
    public static Vec3d clampEjectVelocity(Vec3d raw) {
        if (raw == null) {
            return Vec3d.ZERO;
        }
        double lenSq = raw.lengthSquared();
        double maxSq = MAX_EJECT_SPEED * MAX_EJECT_SPEED;
        if (lenSq <= maxSq) {
            return raw;
        }
        double scale = MAX_EJECT_SPEED / Math.sqrt(lenSq);
        return raw.scale(scale);
    }

    /** Returns true if a non-zero relative seat offset is within {@link #MAX_LINK_DISTANCE} blocks. */
    public static boolean isLinkOffsetWithinRange(GridPos offset) {
        if (offset == null || offset.isZero()) {
            return false;
        }
        double maxSq = (double) MAX_LINK_DISTANCE * MAX_LINK_DISTANCE;
        return offset.distSqr(GridPos.ZERO) <= maxSq;
    }

    /**
     * Client-side state machine requiring two quick Shift taps within {@link #DOUBLE_TAP_WINDOW_TICKS}
     * to leave a protected Pod / Seat Controller seat, while still forwarding Shift as a pilot control.
     */
    public static final class ShiftDismountGuard {
        public record GuardStep(boolean pilotShiftActive, boolean allowVanillaDismount, boolean showHint) {}

        private boolean prevRawShift;
        private boolean dismountUnlocked;
        private long lastTapTick = -1L;

        public GuardStep step(boolean rawShift, long tick, boolean protectionEnabled) {
            if (!protectionEnabled) {
                reset();
                return new GuardStep(rawShift, rawShift, false);
            }

            if (!rawShift) {
                prevRawShift = false;
                dismountUnlocked = false;
                return new GuardStep(false, false, false);
            }

            boolean risingEdge = !prevRawShift;
            prevRawShift = true;

            if (risingEdge) {
                boolean isDoubleTap = lastTapTick >= 0L
                        && tick >= lastTapTick
                        && (tick - lastTapTick) <= DOUBLE_TAP_WINDOW_TICKS;
                if (isDoubleTap) {
                    dismountUnlocked = true;
                    lastTapTick = -1L;
                    return new GuardStep(true, true, false);
                }
                lastTapTick = tick;
                dismountUnlocked = false;
                return new GuardStep(true, false, true);
            }

            return new GuardStep(true, dismountUnlocked, false);
        }

        public void reset() {
            prevRawShift = false;
            dismountUnlocked = false;
            lastTapTick = -1L;
        }
    }
}
