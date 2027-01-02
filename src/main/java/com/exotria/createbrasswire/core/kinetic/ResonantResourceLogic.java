package com.exotria.createbrasswire.core.kinetic;

/**
 * Pure-Java math for Brasswire's two Tier 1–2 Gate Math Resource Loops:
 * <ol>
 *     <li><b>Modulo-Timed Window Harvesting:</b> Resonant Crystal Clusters align every
 *         {@value #WINDOW_PERIOD_TICKS} ticks for {@value #WINDOW_DURATION_TICKS} ticks
 *         ({@code WorldTime % 2400 <= 60}), yielding Pristine Shards on a wired rising-edge
 *         harvest pulse inside the window.</li>
 *     <li><b>Dynamic Ore-Resonance Matching:</b> Raw Resonant Ore chunks carry a per-item
 *         {@code OreFreq} (8..56 Hz). Matching the mill RPM to {@code Clamp(OreFreq * 2 + 16, 32, 128)}
 *         yields 3× Resonant Dust and a 25% chance at an intact Resonant Crystal Cluster.</li>
 * </ol>
 *
 * <p>Zero {@code net.minecraft.*} imports so both loops can be unit-tested headlessly.
 */
public final class ResonantResourceLogic {

    // Loop 1: Modulo-Timed Window Harvesting
    public static final long WINDOW_PERIOD_TICKS = 2400L;
    public static final long WINDOW_DURATION_TICKS = 60L;
    public static final int MAX_CLUSTER_AGE = 3;

    // Loop 2: Dynamic Ore-Resonance Matching
    public static final double ORE_FREQ_MIN = 8.0;
    public static final double ORE_FREQ_MAX = 56.0;
    public static final double RPM_MIN = 32.0;
    public static final double RPM_MAX = 128.0;
    public static final double RPM_MATCH_TOLERANCE = 4.0;
    public static final double TUNED_LOCK_RATIO_THRESHOLD = 0.60;
    public static final double INTACT_CRYSTAL_CHANCE = 0.25;

    public static final int BASE_MILL_TICKS = 60;
    public static final int STANDARD_DUST_YIELD = 1;
    public static final int TUNED_DUST_YIELD = 3;

    private ResonantResourceLogic() {}

    /** Outcome of a wired rising-edge harvest trigger on a Resonant Crystal Cluster. */
    public enum HarvestOutcome {
        NONE,
        STANDARD_SHARD,
        PRISTINE_SHARD
    }

    /** Outcome of completing one Raw Resonant Ore milling cycle. */
    public record MillYieldResult(int dustCount, boolean intactCrystal, boolean tuned) {}

    // ---- Loop 1: Window Harvesting ----

    /** Returns {@code floorMod(worldTime, 2400)} in {@code [0, 2399]}. */
    public static long windowPhase(long worldTime) {
        return Math.floorMod(worldTime, WINDOW_PERIOD_TICKS);
    }

    /** Returns true when {@code worldTime % 2400} is inside the inclusive alignment window {@code [0..60]}. */
    public static boolean isWindowAligned(long worldTime) {
        return windowPhase(worldTime) <= WINDOW_DURATION_TICKS;
    }

    /** Evaluates a wired harvest pulse against cluster maturity and the current alignment window. */
    public static HarvestOutcome evaluateWiredHarvest(boolean mature, boolean harvestRisingEdge, long worldTime) {
        if (!mature || !harvestRisingEdge) {
            return HarvestOutcome.NONE;
        }
        return isWindowAligned(worldTime) ? HarvestOutcome.PRISTINE_SHARD : HarvestOutcome.STANDARD_SHARD;
    }

    /** Manual breaking always yields standard shards (never pristine). */
    public static int manualBreakShardCount(int age, int randomBonus01) {
        return age >= MAX_CLUSTER_AGE ? 1 + (randomBonus01 > 0 ? 1 : 0) : 0;
    }

    // ---- Loop 2: Ore-Resonance Matching ----

    /** Sanitizes a per-item {@code OreFreq} into {@code [ORE_FREQ_MIN, ORE_FREQ_MAX]}, or {@code 0} if absent/invalid. */
    public static double sanitizeOreFreq(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return 0.0;
        }
        return Math.max(ORE_FREQ_MIN, Math.min(ORE_FREQ_MAX, raw));
    }

    /** Rolls an integer resonance frequency in {@code [8, 56]} Hz so target RPM values are clean even integers. */
    public static float quantizeRolledFreq(double unitRandom01) {
        double u = Double.isFinite(unitRandom01) ? Math.max(0.0, Math.min(1.0, unitRandom01)) : 0.0;
        double span = ORE_FREQ_MAX - ORE_FREQ_MIN;
        return (float) (ORE_FREQ_MIN + Math.rint(u * span));
    }

    /** Exact target RPM formula: {@code Clamp(OreFreq * 2 + 16, 32, 128)} (0 when {@code oreFreq <= 0}). */
    public static double computeTargetMillRpm(double oreFreq) {
        double clean = sanitizeOreFreq(oreFreq);
        if (clean <= 0.0) {
            return 0.0;
        }
        return Math.max(RPM_MIN, Math.min(RPM_MAX, clean * 2.0 + 16.0));
    }

    /** Returns true when absolute shaft speed is within {@value #RPM_MATCH_TOLERANCE} RPM of target resonance. */
    public static boolean isRpmMatched(double actualAbsRpm, double oreFreq) {
        double target = computeTargetMillRpm(oreFreq);
        if (target <= 0.0 || !Double.isFinite(actualAbsRpm)) {
            return false;
        }
        return Math.abs(Math.abs(actualAbsRpm) - target) <= RPM_MATCH_TOLERANCE;
    }

    /** Computes milling output dust and optional intact Resonant Crystal Cluster based on matched-tick ratio. */
    public static MillYieldResult computeMillYield(int matchedTicks, int totalTicks, double crystalRoll01) {
        boolean tuned = totalTicks > 0 && ((double) matchedTicks / totalTicks) >= TUNED_LOCK_RATIO_THRESHOLD;
        if (!tuned) {
            return new MillYieldResult(STANDARD_DUST_YIELD, false, false);
        }
        double roll = Double.isFinite(crystalRoll01) ? crystalRoll01 : 1.0;
        boolean intact = roll >= 0.0 && roll < INTACT_CRYSTAL_CHANCE;
        return new MillYieldResult(TUNED_DUST_YIELD, intact, true);
    }
}
