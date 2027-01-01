package com.exotria.createbrasswire.core.analog;

import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Arrays;
import java.util.Locale;

/**
 * Pure-Java per-slot hardware modifiers shared by 3x3 micro-controls and pushbuttons:
 * flip-up safety guard, spring-return, multi-notch throttle detents, and keyed lock.
 */
public record ControlHardwareModifiers(
        boolean safetyGuard,
        boolean springReturn,
        int throttleDetents,
        boolean keyedLock,
        String lockKey
) {
    public static final int MAX_LOCK_KEY_LEN = 32;
    public static final ControlHardwareModifiers NONE =
            new ControlHardwareModifiers(false, false, 0, false, "");

    private static final int[] DETENT_PRESETS = {0, 3, 5, 7, 9};
    private static final double DEDUP_EPSILON = 1e-6;

    public ControlHardwareModifiers {
        throttleDetents = sanitizeThrottleDetents(throttleDetents);
        lockKey = WireValue.truncateString(lockKey == null ? "" : lockKey.trim(), MAX_LOCK_KEY_LEN);
    }

    public boolean isDefault() {
        return !safetyGuard && !springReturn && throttleDetents == 0 && !keyedLock && lockKey.isEmpty();
    }

    public static int sanitizeThrottleDetents(int raw) {
        return raw <= 0 ? 0 : Math.max(3, Math.min(9, raw));
    }

    /** Cycles throttle detent presets: {@code 0 -> 3 -> 5 -> 7 -> 9 -> 0}. */
    public static int nextThrottleDetentsPreset(int current) {
        for (int i = 0; i < DETENT_PRESETS.length; i++) {
            if (DETENT_PRESETS[i] == current) {
                return DETENT_PRESETS[(i + 1) % DETENT_PRESETS.length];
            }
        }
        return DETENT_PRESETS[0];
    }

    /**
     * Computes sorted interior detent positions in {@code (0.0, 1.0)}.
     * Combines multi-notch throttle detents with an optional center detent without duplicates.
     */
    public static double[] computeDetentPositions(boolean centerDetent, int throttleDetents) {
        int n = sanitizeThrottleDetents(throttleDetents);
        double[] temp = new double[Math.max(1, n)];
        int count = 0;
        if (n >= 3) {
            for (int k = 1; k <= n - 2; k++) {
                temp[count++] = k / (double) (n - 1);
            }
        }
        if (centerDetent) {
            boolean alreadyPresent = false;
            for (int i = 0; i < count; i++) {
                if (Math.abs(temp[i] - 0.5) <= DEDUP_EPSILON) {
                    alreadyPresent = true;
                    break;
                }
            }
            if (!alreadyPresent) {
                temp[count++] = 0.5;
            }
        }
        if (count == 0) {
            return new double[0];
        }
        double[] result = Arrays.copyOf(temp, count);
        Arrays.sort(result);
        return result;
    }

    public double[] detentPositions(boolean centerDetent) {
        return computeDetentPositions(centerDetent, throttleDetents);
    }

    /**
     * Checks whether a held item satisfies this control's keyed lock.
     * Blank {@code lockKey} accepts any Tripwire Hook as a universal mechanical key.
     */
    public boolean matchesKey(String heldItemId, String heldCustomName, boolean isTripwireHook) {
        if (lockKey.isEmpty()) {
            return isTripwireHook;
        }
        String target = lockKey.toLowerCase(Locale.ROOT);
        if (heldCustomName != null && heldCustomName.trim().toLowerCase(Locale.ROOT).equals(target)) {
            return true;
        }
        if (heldItemId != null) {
            String itemId = heldItemId.trim().toLowerCase(Locale.ROOT);
            return itemId.equals(target) || itemId.endsWith(":" + target);
        }
        return false;
    }

    public String displayKeyHint() {
        return lockKey.isEmpty() ? "Tripwire Hook" : lockKey;
    }

    /** Returns a copy suitable for pushbuttons (throttle detents are analog-only). */
    public ControlHardwareModifiers forButton() {
        return throttleDetents == 0
                ? this
                : new ControlHardwareModifiers(safetyGuard, springReturn, 0, keyedLock, lockKey);
    }
}
