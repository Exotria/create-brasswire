package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Locale;

/**
 * Pure-Java validation and sanitization policy shared by {@code ModuleConfigPayload} and
 * polymorphic {@code ChipSlotModule} implementations.
 *
 * <p>Lives in {@code core/} so bounds checking, module-ID matching, and reach tolerances can be
 * tested headlessly in JUnit without Minecraft bootstrap.
 */
public final class ModuleConfigPolicy {

    public static final long MAX_CONFIG_NBT_BYTES = 32_768L;
    public static final int MAX_MODULE_ID_LEN = 64;
    public static final int MAX_LABEL_LEN = 48;
    public static final int MAX_CONSTANT_OVERRIDES = 16;
    public static final double GUI_REACH_MARGIN_BLOCKS = 2.0;

    private static final double MIN_BASE_REACH = 6.0;
    private static final double DEFAULT_BASE_REACH = 10.0;

    private ModuleConfigPolicy() {}

    /** Returns true when {@code slot} falls inside {@code [0, slotCount)}. */
    public static boolean isValidSlotIndex(int slot, int slotCount) {
        return slotCount > 0 && slot >= 0 && slot < slotCount;
    }

    /**
     * Confirms a client config packet targets the same module type currently occupying the slot,
     * rejecting stale packets sent right after a chip swap or reclaim.
     */
    public static boolean matchesSlotModule(String occupiedModuleId, String requestedModuleId) {
        if (occupiedModuleId == null || requestedModuleId == null) {
            return false;
        }
        String occupied = occupiedModuleId.trim();
        String requested = requestedModuleId.trim();
        if (occupied.isEmpty() || requested.isEmpty()) {
            return false;
        }
        return occupied.toLowerCase(Locale.ROOT).equals(requested.toLowerCase(Locale.ROOT));
    }

    /** Computes the allowed server-side distance for applying an open chip GUI packet. */
    public static double computeAllowedConfigReach(double effectiveToolReach) {
        double base = Double.isFinite(effectiveToolReach) ? effectiveToolReach : DEFAULT_BASE_REACH;
        return Math.max(MIN_BASE_REACH, base) + GUI_REACH_MARGIN_BLOCKS;
    }

    /** Returns true when {@code distanceSqr} lies within the allowed GUI config reach. */
    public static boolean isWithinConfigReach(double distanceSqr, double effectiveToolReach) {
        if (!Double.isFinite(distanceSqr) || distanceSqr < 0.0) {
            return false;
        }
        double allowed = computeAllowedConfigReach(effectiveToolReach);
        return distanceSqr <= allowed * allowed;
    }

    public static int sanitizeButtonPulseTicks(int pulseTicks) {
        return Math.max(1, Math.min(400, pulseTicks));
    }

    public static double sanitizeFiniteOrDefault(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
    }

    public static int sanitizeRgb24(int rgb) {
        return rgb & 0xFFFFFF;
    }

    public static String sanitizeLabel(String rawLabel) {
        return WireValue.truncateString(rawLabel == null ? "" : rawLabel.trim(), MAX_LABEL_LEN);
    }
}
