package com.exotria.createbrasswire.core.tool;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Pure-Java slot layout and favorites-cycling helpers for the Toolgun Internal Magazine
 * ({@code ItemContainerContents}) and {@code Chip Placer} mode.
 *
 * <p>Magazine slot layout (12 slots total, each capped at standard 64 stack size so vanilla
 * {@code ItemContainerContents} serialization stays 100% compliant):
 * <ul>
 *     <li>Slots {@code 0..2}: Tier 1 Blank Brass Chips (up to 192)</li>
 *     <li>Slots {@code 3..5}: Tier 2 Blank Electron Chips (up to 192)</li>
 *     <li>Slots {@code 6..8}: Tier 3 Blank Precision Chips (up to 192)</li>
 *     <li>Slots {@code 9..11}: Overflow stash for 3 preserved/stateful chips</li>
 * </ul>
 */
public final class ChipMagazineMath {

    public static final int SLOTS_PER_TIER = 3;
    public static final int TIER_SLOT_COUNT = SLOTS_PER_TIER * 3; // 9
    public static final int OVERFLOW_SLOT_START = TIER_SLOT_COUNT; // 9
    public static final int OVERFLOW_SLOT_COUNT = 3;
    public static final int TOTAL_MAGAZINE_SLOTS = TIER_SLOT_COUNT + OVERFLOW_SLOT_COUNT; // 12
    public static final int MAX_FAVORITES = 8;

    private ChipMagazineMath() {}

    public static int tierSlotStart(ChipTier tier) {
        return tier.ordinal() * SLOTS_PER_TIER;
    }

    public static int tierSlotEndExclusive(ChipTier tier) {
        return tierSlotStart(tier) + SLOTS_PER_TIER;
    }

    public static boolean isOverflowSlot(int slot) {
        return slot >= OVERFLOW_SLOT_START && slot < TOTAL_MAGAZINE_SLOTS;
    }

    /** Cleans, deduplicates, validates against {@link ChipCatalog}, and caps favorites to {@link #MAX_FAVORITES}. */
    public static List<String> sanitizeFavorites(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return ChipCatalog.DEFAULT_FAVORITES;
        }
        LinkedHashSet<String> valid = new LinkedHashSet<>();
        for (String id : raw) {
            if (ChipCatalog.contains(id)) {
                valid.add(id);
                if (valid.size() >= MAX_FAVORITES) {
                    break;
                }
            }
        }
        return valid.isEmpty() ? ChipCatalog.DEFAULT_FAVORITES : List.copyOf(valid);
    }

    /** Toggles {@code entryId} in the pinned favorites row (respecting {@link #MAX_FAVORITES}). */
    public static List<String> toggleFavorite(List<String> current, String entryId) {
        if (!ChipCatalog.contains(entryId)) {
            return sanitizeFavorites(current);
        }
        List<String> list = new ArrayList<>(sanitizeFavorites(current));
        if (list.contains(entryId)) {
            if (list.size() > 1) {
                list.remove(entryId);
            }
            return List.copyOf(list);
        }
        if (list.size() >= MAX_FAVORITES) {
            list.remove(list.size() - 1);
        }
        list.add(entryId);
        return List.copyOf(list);
    }

    /**
     * Cycles through pinned favorites via {@code Shift + Scroll}.
     * If {@code currentId} is not currently in {@code favorites}, jumps to the first (or last for negative delta)
     * favorite cleanly.
     */
    public static String cycleFavorite(List<String> favorites, String currentId, int delta) {
        List<String> favs = sanitizeFavorites(favorites);
        if (favs.isEmpty()) {
            return ChipCatalog.DEFAULT_ENTRY_ID;
        }
        if (delta == 0) {
            return ChipCatalog.contains(currentId) ? currentId : favs.get(0);
        }
        int idx = favs.indexOf(currentId);
        if (idx < 0) {
            return delta > 0 ? favs.get(0) : favs.get(favs.size() - 1);
        }
        int next = Math.floorMod(idx + delta, favs.size());
        return favs.get(next);
    }
}
