package com.exotria.createbrasswire.core.tool;

import java.util.Locale;

/**
 * Immutable catalog definition of a single 3x3 micro-module flashable by the Brass Toolgun
 * in {@code Chip Placer} mode.
 *
 * <p>Pure Java ({@code core/}) so catalog filtering, tier mapping, and texture coverage checks
 * run headlessly in JUnit without Minecraft bootstrap.
 */
public record ChipCatalogEntry(
        String id,
        String displayName,
        String description,
        ChipCategory category,
        ChipTier tier,
        String targetBlockId,
        String slotKindId,
        String gateId,
        String spriteKey,
        boolean creativeOnly
) {
    public static final String BLOCK_WIRE_GATE = "wire_gate";

    public ChipCatalogEntry(
            String id,
            String displayName,
            String description,
            ChipCategory category,
            ChipTier tier,
            String targetBlockId,
            String slotKindId,
            String gateId,
            String spriteKey
    ) {
        this(id, displayName, description, category, tier, targetBlockId, slotKindId, gateId, spriteKey, false);
    }

    public ChipCatalogEntry {
        id = id == null ? "" : id.trim();
        displayName = displayName == null ? id : displayName;
        description = description == null ? "" : description;
        category = category == null ? ChipCategory.LOGIC_MATH : category;
        tier = tier == null ? ChipTier.TIER_1 : tier;
        targetBlockId = targetBlockId == null ? BLOCK_WIRE_GATE : targetBlockId;
        slotKindId = slotKindId == null ? "" : slotKindId;
        gateId = gateId == null ? "" : gateId;
        spriteKey = spriteKey == null ? "gate_add" : spriteKey;
    }

    /** True when this chip lives on the shared mixable 3x3 {@code wire_gate} board. */
    public boolean isWireGateBoardChip() {
        return BLOCK_WIRE_GATE.equals(targetBlockId);
    }

    /** True when this entry flashes a specific {@code GateRegistry} gate op. */
    public boolean isGateOp() {
        return isWireGateBoardChip() && "gate".equals(slotKindId) && !gateId.isEmpty();
    }

    /** Case-insensitive search across display name, ID, gate ID, tier badge, category, and description. */
    public boolean matchesQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return true;
        }
        String q = rawQuery.trim().toLowerCase(Locale.ROOT);
        String[] terms = q.split("\\s+");
        String haystack = (displayName + " " + id + " " + gateId + " " + tier.shortBadge()
                + " " + category.defaultLabel() + " " + description).toLowerCase(Locale.ROOT);
        for (String term : terms) {
            if (!term.isEmpty() && !haystack.contains(term)) {
                return false;
            }
        }
        return true;
    }
}
