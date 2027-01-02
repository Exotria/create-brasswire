package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.List;

/**
 * Pure-Java math and guardrails for the pared-down {@code Zone Census} ({@code chip:zone_census}).
 *
 * <p>Enforces the tighter {@code 8x5x8} default scan box (half-extents {@code 4 x 2.5 x 4}, hard
 * cap {@code 16m} radius), single category selector, and {@code 64}-entity hard early exit.
 */
public final class ZoneCensusMath {

    public static final double DEFAULT_HALF_XZ = 4.0; // 8x8 horizontal footprint
    public static final double DEFAULT_HALF_Y = 2.5;  // 5 blocks tall
    public static final double MIN_HALF_EXTENT = 1.0;
    public static final double MAX_HALF_EXTENT = 16.0;
    public static final int HARD_ENTITY_CAP = 64;

    public enum Category {
        HOSTILES(0, "Hostiles"),
        PASSIVES(1, "Passives"),
        PLAYERS(2, "Players"),
        LOOSE_ITEMS(3, "Loose Items"),
        ALL_LIVING(4, "All Living");

        private final int index;
        private final String displayName;

        Category(int index, String displayName) {
            this.index = index;
            this.displayName = displayName;
        }

        public int index() { return index; }
        public String displayName() { return displayName; }

        public Category next() {
            Category[] all = values();
            return all[(index + 1) % all.length];
        }

        public static Category fromIndex(double raw) {
            if (!Double.isFinite(raw)) {
                return HOSTILES;
            }
            Category[] all = values();
            int idx = Math.floorMod((int) Math.rint(raw), all.length);
            return all[idx];
        }
    }

    public record Candidate(TargetRef target, Vec3d worldPos) {}

    public record CensusResult(
            int count,
            boolean triggered,
            TargetRef closestTarget,
            Vec3d closestPos,
            double closestDist
    ) {
        public static final CensusResult EMPTY = new CensusResult(0, false, TargetRef.EMPTY, Vec3d.ZERO, 0.0);
    }

    private ZoneCensusMath() {}

    public static double clampHalfXZ(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_HALF_XZ;
        }
        return Math.max(MIN_HALF_EXTENT, Math.min(MAX_HALF_EXTENT, raw));
    }

    public static double clampHalfY(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_HALF_Y;
        }
        return Math.max(MIN_HALF_EXTENT, Math.min(MAX_HALF_EXTENT, raw));
    }

    /** Reduces up to {@link #HARD_ENTITY_CAP} matching candidates into the 5 streamlined outputs. */
    public static CensusResult summarize(Vec3d sensorPos, List<Candidate> candidates) {
        if (sensorPos == null || candidates == null || candidates.isEmpty()) {
            return CensusResult.EMPTY;
        }
        int capped = Math.min(HARD_ENTITY_CAP, candidates.size());
        double bestDistSq = Double.POSITIVE_INFINITY;
        TargetRef bestTarget = TargetRef.EMPTY;
        Vec3d bestPos = Vec3d.ZERO;

        for (int i = 0; i < capped; i++) {
            Candidate c = candidates.get(i);
            if (c == null || c.worldPos() == null) {
                continue;
            }
            double dx = c.worldPos().x() - sensorPos.x();
            double dy = c.worldPos().y() - sensorPos.y();
            double dz = c.worldPos().z() - sensorPos.z();
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                bestTarget = c.target() == null ? TargetRef.EMPTY : c.target();
                bestPos = c.worldPos();
            }
        }

        if (!Double.isFinite(bestDistSq)) {
            return CensusResult.EMPTY;
        }
        return new CensusResult(capped, true, bestTarget, bestPos, Math.sqrt(bestDistSq));
    }
}
