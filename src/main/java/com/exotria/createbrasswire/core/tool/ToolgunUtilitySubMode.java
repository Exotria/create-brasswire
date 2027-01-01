package com.exotria.createbrasswire.core.tool;

import java.util.List;
import java.util.Locale;

/**
 * Active sub-tool inside {@link ToolgunMode#UTILITY}, cycled via {@code Shift + Scroll}.
 *
 * <p>Grouping the 5 engineering utility tools under one radial sector keeps the Radial Mode Wheel
 * a clean, fast-to-flick 8-sector octagon while giving every utility tool zero-keybind access.
 */
public enum ToolgunUtilitySubMode {
    DUPLICATOR("duplicator", 0xFB923C, "DUP"),
    LABEL_TOOL("label_tool", 0xFBBF24, "LBL"),
    RULER("ruler", 0x38BDF8, "RUL"),
    MASS_INSPECTOR("mass_inspector", 0xF43F5E, "CoM"),
    LINKER("linker", 0xA855F7, "LNK");

    private static final List<ToolgunUtilitySubMode> ORDER = List.of(
            DUPLICATOR, LABEL_TOOL, RULER, MASS_INSPECTOR, LINKER
    );

    private final String serializedName;
    private final int accentRgb;
    private final String shortBadge;

    ToolgunUtilitySubMode(String serializedName, int accentRgb, String shortBadge) {
        this.serializedName = serializedName;
        this.accentRgb = accentRgb & 0xFFFFFF;
        this.shortBadge = shortBadge;
    }

    public String serializedName() {
        return serializedName;
    }

    public int accentRgb() {
        return accentRgb;
    }

    public String shortBadge() {
        return shortBadge;
    }

    public String nameTranslationKey() {
        return "toolgun.create_brasswire.utility." + serializedName;
    }

    public String hintTranslationKey() {
        return "hud.create_brasswire.utility_" + serializedName + "_hint";
    }

    public static List<ToolgunUtilitySubMode> ordered() {
        return ORDER;
    }

    /**
     * Parses a persisted sub-mode ID, falling back safely to {@link #DUPLICATOR} for unknown or
     * missing values so older saves never fail to deserialize.
     */
    public static ToolgunUtilitySubMode byNameOrDefault(String name) {
        if (name == null || name.isBlank()) {
            return DUPLICATOR;
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        for (ToolgunUtilitySubMode sub : values()) {
            if (sub.serializedName.equals(normalized)) {
                return sub;
            }
        }
        return DUPLICATOR;
    }

    /** Cycles cleanly through the 5 utility sub-tools by {@code delta} steps. */
    public ToolgunUtilitySubMode step(int delta) {
        int idx = ORDER.indexOf(this);
        if (idx < 0) {
            return DUPLICATOR;
        }
        int next = Math.floorMod(idx + delta, ORDER.size());
        return ORDER.get(next);
    }
}
