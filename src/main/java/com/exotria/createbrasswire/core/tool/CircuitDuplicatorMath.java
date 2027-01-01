package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.WireConnection;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java substrate cost aggregation and internal-jumper filtering for the Brass Toolgun's
 * Circuit Duplicator sub-tool.
 *
 * <p>When copying a 3x3 {@code WireGateBlock} face, internal jumpers ({@code sourceOffset == ZERO})
 * belong strictly to the circuit board and are preserved verbatim on paste, whereas external wires
 * pointing to other blocks in the world are stripped so pasted boards never create phantom links.
 */
public final class CircuitDuplicatorMath {

    private CircuitDuplicatorMath() {}

    public record BlueprintCost(
            int totalSlots,
            int tier1Count,
            int tier2Count,
            int tier3Count,
            int internalJumperCount
    ) {
        public static final BlueprintCost EMPTY = new BlueprintCost(0, 0, 0, 0, 0);

        public boolean isEmpty() {
            return totalSlots <= 0;
        }

        public int countFor(ChipTier tier) {
            if (tier == null) {
                return 0;
            }
            return switch (tier) {
                case TIER_1 -> tier1Count;
                case TIER_2 -> tier2Count;
                case TIER_3 -> tier3Count;
            };
        }

        public String formatCompact() {
            StringBuilder sb = new StringBuilder();
            if (tier1Count > 0) sb.append("T1:").append(tier1Count);
            if (tier2Count > 0) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append("T2:").append(tier2Count);
            }
            if (tier3Count > 0) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append("T3:").append(tier3Count);
            }
            if (sb.isEmpty()) {
                return "0";
            }
            return sb.toString();
        }
    }

    /** Computes required Tier 1/2/3 Blank Chip counts for a copied 3x3 circuit board. */
    public static BlueprintCost computeCost(List<ChipTier> occupiedSlotTiers, int internalJumperCount) {
        if (occupiedSlotTiers == null || occupiedSlotTiers.isEmpty()) {
            return BlueprintCost.EMPTY;
        }
        int t1 = 0;
        int t2 = 0;
        int t3 = 0;
        for (ChipTier tier : occupiedSlotTiers) {
            if (tier == null) {
                t1++;
                continue;
            }
            switch (tier) {
                case TIER_1 -> t1++;
                case TIER_2 -> t2++;
                case TIER_3 -> t3++;
            }
        }
        return new BlueprintCost(t1 + t2 + t3, t1, t2, t3, Math.max(0, internalJumperCount));
    }

    /** True when {@code conn} is an internal jumper between two chips on the same 3x3 board. */
    public static boolean isInternalSameBlockJumper(WireConnection conn) {
        return conn != null && GridPos.ZERO.equals(conn.sourceOffset());
    }

    /**
     * Returns a copy of {@code connections} retaining only same-block internal jumpers whose
     * {@code sourceSlot} is within {@code [0, maxSlots)} and present in {@code occupiedMask}.
     */
    public static Map<String, WireConnection> filterInternalJumpers(
            Map<String, WireConnection> connections,
            int occupiedMask,
            int maxSlots
    ) {
        Map<String, WireConnection> filtered = new LinkedHashMap<>();
        if (connections == null || connections.isEmpty()) {
            return filtered;
        }
        for (Map.Entry<String, WireConnection> entry : connections.entrySet()) {
            WireConnection conn = entry.getValue();
            if (!isInternalSameBlockJumper(conn)) {
                continue;
            }
            int srcSlot = conn.sourceSlot();
            if (srcSlot < 0 || srcSlot >= maxSlots) {
                continue;
            }
            if ((occupiedMask & (1 << srcSlot)) == 0) {
                continue;
            }
            filtered.put(entry.getKey(), conn);
        }
        return filtered;
    }
}
