package com.exotria.createbrasswire.core.tool;

import java.util.Locale;

/**
 * Stackable Blank Chip substrate tiers flashed on placement by the Multi-Mode Brass Toolgun
 * (and requested in aggregate by Create's Schematicannon and the Circuit Duplicator).
 *
 * <p>Pure Java ({@code core/}) with zero Minecraft imports for fast headless unit testing.
 */
public enum ChipTier {
    TIER_1("tier_1", 1, "blank_brass_chip", "T1", 0xD97706),
    TIER_2("tier_2", 2, "blank_electron_chip", "T2", 0x38BDF8),
    TIER_3("tier_3", 3, "blank_precision_chip", "T3", 0xA855F7);

    private final String serializedName;
    private final int level;
    private final String itemId;
    private final String shortBadge;
    private final int accentRgb;

    ChipTier(String serializedName, int level, String itemId, String shortBadge, int accentRgb) {
        this.serializedName = serializedName;
        this.level = level;
        this.itemId = itemId;
        this.shortBadge = shortBadge;
        this.accentRgb = accentRgb & 0xFFFFFF;
    }

    public String serializedName() {
        return serializedName;
    }

    /** 1-based tier number (1, 2, or 3). */
    public int level() {
        return level;
    }

    /** Registry path under {@code create_brasswire:} for this tier's Blank Chip item. */
    public String itemId() {
        return itemId;
    }

    /** Compact badge text ({@code T1}, {@code T2}, {@code T3}) for browser cards and HUD readouts. */
    public String shortBadge() {
        return shortBadge;
    }

    public int accentRgb() {
        return accentRgb;
    }

    public String itemTranslationKey() {
        return "item.create_brasswire." + itemId;
    }

    public static ChipTier byNameOrDefault(String name) {
        if (name == null || name.isBlank()) {
            return TIER_1;
        }
        String norm = name.trim().toLowerCase(Locale.ROOT);
        for (ChipTier tier : values()) {
            if (tier.serializedName.equals(norm) || tier.itemId.equals(norm) || tier.shortBadge.equalsIgnoreCase(norm)) {
                return tier;
            }
        }
        return TIER_1;
    }

    public static ChipTier byItemIdOrNull(String itemPath) {
        if (itemPath == null || itemPath.isBlank()) {
            return null;
        }
        for (ChipTier tier : values()) {
            if (tier.itemId.equals(itemPath)) {
                return tier;
            }
        }
        return null;
    }
}
