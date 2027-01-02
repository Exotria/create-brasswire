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

    /** Returns true if the given bit is set in {@code mask}. */
    public static boolean hasKey(byte mask, int bit) {
        return ((mask & MASK_ALL) & bit) != 0;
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
