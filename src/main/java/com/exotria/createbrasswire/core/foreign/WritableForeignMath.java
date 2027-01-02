package com.exotria.createbrasswire.core.foreign;

/**
 * Pure-Java normalization &amp; bitmask helpers for curated writable Vanilla &amp; Create
 * {@code DataAttachment} foreign wire nodes (Crafter, Sign, Bell, Create Speed Controller,
 * Create Nixie Tube).
 */
public final class WritableForeignMath {

    public static final int CRAFTER_SLOT_COUNT = 9;
    public static final int CRAFTER_MAX_MASK = (1 << CRAFTER_SLOT_COUNT) - 1; // 511
    public static final int SIGN_MAX_LINE_LENGTH = 45;
    public static final int NIXIE_MAX_TEXT_LENGTH = 64;
    public static final int SPEED_CONTROLLER_MAX_RPM = 256;

    private WritableForeignMath() {}

    /** Clamps a wired Crafter {@code DisableMask} number into the valid 9-bit range {@code 0..511}. */
    public static int clampCrafterDisableMask(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) return 0;
        long rounded = Math.round(raw);
        return (int) Math.max(0L, Math.min(CRAFTER_MAX_MASK, rounded));
    }

    /** True when slot {@code 0..8} should be disabled according to {@code disableMask}. */
    public static boolean isCrafterSlotDisabled(int disableMask, int slotIndex) {
        if (slotIndex < 0 || slotIndex >= CRAFTER_SLOT_COUNT) return false;
        return ((disableMask >> slotIndex) & 1) != 0;
    }

    /** Encodes a 9-slot disabled boolean array back into a {@code 0..511} bitmask. */
    public static int encodeCrafterDisableMask(boolean[] disabledSlots) {
        if (disabledSlots == null) return 0;
        int mask = 0;
        int len = Math.min(CRAFTER_SLOT_COUNT, disabledSlots.length);
        for (int i = 0; i < len; i++) {
            if (disabledSlots[i]) {
                mask |= (1 << i);
            }
        }
        return mask;
    }

    /** Clamps Create Rotational Speed Controller {@code TargetRPM} to {@code -256..256}. */
    public static int clampCreateSpeedControllerRpm(double raw) {
        if (!Double.isFinite(raw)) return 0;
        int r = (int) Math.round(raw);
        return Math.max(-SPEED_CONTROLLER_MAX_RPM, Math.min(SPEED_CONTROLLER_MAX_RPM, r));
    }

    /** Sanitizes a single Vanilla Sign line (no newlines, bounded length). */
    public static String sanitizeSignLine(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String clean = raw.replace('\n', ' ').replace('\r', ' ');
        return clean.length() > SIGN_MAX_LINE_LENGTH ? clean.substring(0, SIGN_MAX_LINE_LENGTH) : clean;
    }

    /** Sanitizes text routed to a Create Nixie Tube. */
    public static String sanitizeNixieText(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String clean = raw.replace('\n', ' ').replace('\r', ' ');
        return clean.length() > NIXIE_MAX_TEXT_LENGTH ? clean.substring(0, NIXIE_MAX_TEXT_LENGTH) : clean;
    }
}
