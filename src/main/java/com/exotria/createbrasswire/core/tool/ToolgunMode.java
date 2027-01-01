package com.exotria.createbrasswire.core.tool;

import java.util.List;
import java.util.Locale;

/**
 * Active operating mode of the Multi-Mode Brass Toolgun.
 *
 * <p>Stored purely in {@code core/} with zero Minecraft imports so mode serialization,
 * radial-wheel geometry, and gesture routing can be tested headlessly.
 */
public enum ToolgunMode {
    WIRE("wire", 0xD97706, "W"),
    CHIP_PLACER("chip_placer", 0x22C55E, "P"),
    CONFIGURE("configure", 0x38BDF8, "C"),
    TRACE("trace", 0xA855F7, "T"),
    CONCEAL("conceal", 0x94A3B8, "H"),
    TIDY("tidy", 0xF59E0B, "D"),
    COPY_PASTE("copy_paste", 0x14B8A6, "K"),
    UTILITY("utility", 0xFB923C, "U");

    private static final List<ToolgunMode> WHEEL_ORDER = List.of(
            WIRE, CHIP_PLACER, CONFIGURE, TRACE, CONCEAL, TIDY, COPY_PASTE, UTILITY
    );

    private final String serializedName;
    private final int accentRgb;
    private final String shortGlyph;

    ToolgunMode(String serializedName, int accentRgb, String shortGlyph) {
        this.serializedName = serializedName;
        this.accentRgb = accentRgb & 0xFFFFFF;
        this.shortGlyph = shortGlyph;
    }

    public String serializedName() {
        return serializedName;
    }

    public int accentRgb() {
        return accentRgb;
    }

    /** Short 1-2 character symbol drawn inside radial wheel sectors and compact mode badges. */
    public String shortGlyph() {
        return shortGlyph;
    }

    public String nameTranslationKey() {
        return "toolgun.create_brasswire.mode." + serializedName;
    }

    public String descriptionTranslationKey() {
        return "toolgun.create_brasswire.mode." + serializedName + ".desc";
    }

    /** Ordered list of modes currently exposed on the Radial Mode Wheel. */
    public static List<ToolgunMode> wheelModes() {
        return WHEEL_ORDER;
    }

    /**
     * Parses a persisted mode ID, falling back safely to {@link #WIRE} for unknown or missing values
     * so older saves or downgraded toolgun stacks never crash.
     */
    public static ToolgunMode byNameOrDefault(String name) {
        if (name == null || name.isBlank()) {
            return WIRE;
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        for (ToolgunMode mode : values()) {
            if (mode.serializedName.equals(normalized)) {
                return mode;
            }
        }
        return WIRE;
    }

    /** Cycles cleanly through {@link #wheelModes()} by {@code delta} steps. */
    public ToolgunMode step(int delta) {
        List<ToolgunMode> modes = wheelModes();
        int idx = modes.indexOf(this);
        if (idx < 0) {
            return WIRE;
        }
        int next = Math.floorMod(idx + delta, modes.size());
        return modes.get(next);
    }
}
