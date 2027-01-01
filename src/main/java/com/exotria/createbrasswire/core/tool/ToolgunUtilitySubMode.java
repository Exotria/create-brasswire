package com.exotria.createbrasswire.core.tool;

import java.util.List;
import java.util.Locale;

/**
 * Active sub-tool inside {@link ToolgunMode#UTILITY}, cycled via {@code Shift + Scroll}.
 *
 * <p>Consolidates all 9 engineering &amp; wire-management utilities under the single {@code Utility}
 * sector so the Radial Mode Wheel stays a crisp, fast-to-flick 6-sector hexagon.
 */
public enum ToolgunUtilitySubMode {
    TRACE("trace", 0xA855F7, "TRC"),
    TIDY("tidy", 0xF59E0B, "TDY"),
    CONCEAL("conceal", 0x94A3B8, "HID"),
    COPY_PASTE("copy_paste", 0x14B8A6, "CPY"),
    DUPLICATOR("duplicator", 0xFB923C, "DUP"),
    LABEL_TOOL("label_tool", 0xFBBF24, "LBL"),
    RULER("ruler", 0x38BDF8, "RUL"),
    MASS_INSPECTOR("mass_inspector", 0xF43F5E, "CoM"),
    LINKER("linker", 0xC084FC, "LNK");

    private static final List<ToolgunUtilitySubMode> ORDER = List.of(
            TRACE, TIDY, CONCEAL, COPY_PASTE, DUPLICATOR, LABEL_TOOL, RULER, MASS_INSPECTOR, LINKER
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
     * Parses a persisted sub-mode ID, falling back safely to {@link #TRACE} for unknown or
     * missing values so older saves never fail to deserialize.
     */
    public static ToolgunUtilitySubMode byNameOrDefault(String name) {
        if (name == null || name.isBlank()) {
            return TRACE;
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        for (ToolgunUtilitySubMode sub : values()) {
            if (sub.serializedName.equals(normalized)) {
                return sub;
            }
        }
        return TRACE;
    }

    /** Cycles cleanly through all utility sub-tools by {@code delta} steps. */
    public ToolgunUtilitySubMode step(int delta) {
        int idx = ORDER.indexOf(this);
        if (idx < 0) {
            return TRACE;
        }
        int next = Math.floorMod(idx + delta, ORDER.size());
        return ORDER.get(next);
    }
}
