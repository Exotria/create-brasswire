package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.port.LabelPlateIcon;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.List;
import java.util.Map;

/**
 * Pure-Java Smart Reclaim vs. Preserve classifier for removed 3x3 chips.
 *
 * <p>Stateless / default chips auto-reclaim straight back into a Blank Chip of their {@link ChipTier}
 * inside the Toolgun's magazine, while configured or stateful chips (custom labels, inline port
 * constants, custom formulas, non-zero constants, tuned bridges, etc.) are preserved intact so
 * players never accidentally lose configuration work.
 */
public final class ChipStatePolicy {

    private ChipStatePolicy() {}

    public static boolean hasCustomLabel(String label) {
        return label != null && !label.isBlank();
    }

    /**
     * A gate chip is preserved if it has a custom label or any manually entered inline port constant
     * (including custom Formula {@code Expr}, Format {@code Template}, or tuned PID gains).
     * Otherwise it is stateless/default and cleanly reclaims to a Blank Chip of its tier.
     */
    public static boolean isGateStateful(String gateId, String label, Map<String, WireValue> constantOverrides) {
        if (hasCustomLabel(label)) {
            return true;
        }
        return constantOverrides != null && !constantOverrides.isEmpty();
    }

    /** A Constant Value chip is preserved if labeled or if any channel holds a non-zero value. */
    public static boolean isConstantStateful(String label, List<WireValue> channels) {
        if (hasCustomLabel(label)) {
            return true;
        }
        if (channels != null) {
            for (WireValue v : channels) {
                if (v != null && !WireValue.ZERO.equals(v)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A Button chip is preserved if labeled or customized away from default momentary 10t (0/1, crimson). */
    public static boolean isButtonStateful(
            String label,
            boolean toggle,
            int pulseDuration,
            double onVal,
            double offVal,
            int colorRgb
    ) {
        if (hasCustomLabel(label)) {
            return true;
        }
        return toggle
                || pulseDuration != 10
                || Math.abs(onVal - 1.0) > 1e-9
                || Math.abs(offVal) > 1e-9
                || (colorRgb & 0xFFFFFF) != 0xE11D48;
    }

    /** An Indicator chip is stateless unless given a custom label. */
    public static boolean isIndicatorStateful(String label) {
        return hasCustomLabel(label);
    }

    /** A Label Plate is preserved if it has text, a non-default icon, or a non-default tint. */
    public static boolean isLabelPlateStateful(String label, String iconId, int colorRgb) {
        if (hasCustomLabel(label)) {
            return true;
        }
        boolean defaultIcon = iconId == null || iconId.isEmpty() || LabelPlateIcon.TEXT.id().equals(iconId);
        boolean defaultColor = (colorRgb & 0xFFFFFF) == LabelPlateIcon.DEFAULT_COLOR_RGB;
        return !defaultIcon || !defaultColor;
    }
}
