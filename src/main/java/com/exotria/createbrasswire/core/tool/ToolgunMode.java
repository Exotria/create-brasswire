package com.exotria.createbrasswire.core.tool;

import java.util.List;
import java.util.Locale;

/**
 * Active operating mode of the Multi-Mode Brass Toolgun, plus the 6-sector {@link WheelSlot}
 * layout for the short-press Radial Wheel ({@code Wire}, {@code Chip Placer}, {@code Chip Browser},
 * {@code Configure}, {@code Utility}, and {@code Settings}).
 *
 * <p>Legacy top-level mode IDs ({@code trace}, {@code conceal}, {@code tidy}, {@code copy_paste})
 * migrate transparently to {@link #UTILITY} plus their matching {@link ToolgunUtilitySubMode}.
 */
public enum ToolgunMode {
    WIRE("wire", 0xD97706, "W"),
    CHIP_PLACER("chip_placer", 0x22C55E, "P"),
    CONFIGURE("configure", 0x38BDF8, "C"),
    UTILITY("utility", 0xFB923C, "U");

    /**
     * Ordered 6-sector Radial Wheel slots (clockwise from 12 o'clock): 4 operating modes plus
     * dedicated {@link #CHIP_BROWSER} and {@link #SETTINGS} UI action tabs.
     */
    public enum WheelSlot {
        WIRE(ToolgunMode.WIRE, "wire", 0xD97706, "W"),
        CHIP_PLACER(ToolgunMode.CHIP_PLACER, "chip_placer", 0x22C55E, "P"),
        CHIP_BROWSER(null, "chip_browser", 0x14B8A6, "B"),
        CONFIGURE(ToolgunMode.CONFIGURE, "configure", 0x38BDF8, "C"),
        UTILITY(ToolgunMode.UTILITY, "utility", 0xFB923C, "U"),
        SETTINGS(null, "settings", 0xA855F7, "S");

        private static final List<WheelSlot> ORDER = List.of(
                WIRE, CHIP_PLACER, CHIP_BROWSER, CONFIGURE, UTILITY, SETTINGS
        );

        private final ToolgunMode mode;
        private final String key;
        private final int accentRgb;
        private final String shortGlyph;

        WheelSlot(ToolgunMode mode, String key, int accentRgb, String shortGlyph) {
            this.mode = mode;
            this.key = key;
            this.accentRgb = accentRgb & 0xFFFFFF;
            this.shortGlyph = shortGlyph;
        }

        public ToolgunMode mode() {
            return mode;
        }

        public boolean isActionSlot() {
            return mode == null;
        }

        public int accentRgb() {
            return accentRgb;
        }

        public String shortGlyph() {
            return shortGlyph;
        }

        public String nameTranslationKey() {
            return "toolgun.create_brasswire.mode." + key;
        }

        public String descriptionTranslationKey() {
            return "toolgun.create_brasswire.mode." + key + ".desc";
        }

        public static List<WheelSlot> ordered() {
            return ORDER;
        }
    }

    private static final List<ToolgunMode> WHEEL_ORDER = List.of(
            WIRE, CHIP_PLACER, CONFIGURE, UTILITY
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

    /** Ordered list of operating modes ({@code Wire}, {@code Chip Placer}, {@code Configure}, {@code Utility}). */
    public static List<ToolgunMode> wheelModes() {
        return WHEEL_ORDER;
    }

    /**
     * Parses a persisted mode ID, migrating legacy top-level utility IDs ({@code trace},
     * {@code conceal}, {@code tidy}, {@code copy_paste}) safely to {@link #UTILITY} and unknown
     * values to {@link #WIRE}.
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
        if (legacyUtilitySubMode(normalized) != null) {
            return UTILITY;
        }
        return WIRE;
    }

    /**
     * If {@code rawModeName} was one of the legacy top-level utility modes prior to the condensed
     * wheel refactor, returns the corresponding {@link ToolgunUtilitySubMode}; else {@code null}.
     */
    public static ToolgunUtilitySubMode legacyUtilitySubMode(String rawModeName) {
        if (rawModeName == null || rawModeName.isBlank()) {
            return null;
        }
        return switch (rawModeName.trim().toLowerCase(Locale.ROOT)) {
            case "trace" -> ToolgunUtilitySubMode.TRACE;
            case "conceal" -> ToolgunUtilitySubMode.CONCEAL;
            case "tidy" -> ToolgunUtilitySubMode.TIDY;
            case "copy_paste" -> ToolgunUtilitySubMode.COPY_PASTE;
            default -> null;
        };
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
