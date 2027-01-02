package com.exotria.createbrasswire.core.punchcard;

import java.util.Locale;

/**
 * Pure-Java indexing and smooth shortest-arc drum rotation math for the 16-slot
 * Brass Punchcard Carousel.
 *
 * <p>No {@code net.minecraft.*} imports so all wraparound, skip-empty scanning, name lookup,
 * and drum interpolation behavior can be unit-tested headlessly.
 */
public final class PunchcardCarouselLogic {

    public static final int SLOT_COUNT = 16;
    public static final int MAX_INDEX = SLOT_COUNT - 1;
    public static final double DEGREES_PER_SLOT = 360.0 / SLOT_COUNT; // 22.5°

    private PunchcardCarouselLogic() {}

    public record IndexStepInput(
            int currentIndex,
            boolean selectIndexConnected,
            double selectIndexValue,
            boolean selectNameConnected,
            String selectNameValue,
            boolean nextRisingEdge,
            boolean prevRisingEdge,
            boolean skipEmptyOnStep,
            boolean[] occupiedSlots,
            String[] slotNames
    ) {}

    public static int clampIndex(int idx) {
        return Math.max(0, Math.min(MAX_INDEX, idx));
    }

    public static int clampIndex(double raw) {
        if (!Double.isFinite(raw)) {
            return 0;
        }
        return clampIndex((int) Math.round(raw));
    }

    /**
     * Resolves the Carousel's active slot index according to priority:
     * {@code Next} edge → {@code Prev} edge → {@code SelectName} match → {@code SelectIndex} → hold.
     */
    public static int resolveActiveIndex(IndexStepInput in) {
        int curr = Math.floorMod(in.currentIndex(), SLOT_COUNT);
        boolean[] occ = in.occupiedSlots();
        String[] names = in.slotNames();

        if (in.nextRisingEdge()) {
            return stepOccupied(curr, +1, in.skipEmptyOnStep(), occ);
        }
        if (in.prevRisingEdge()) {
            return stepOccupied(curr, -1, in.skipEmptyOnStep(), occ);
        }
        if (in.selectNameConnected() && in.selectNameValue() != null && !in.selectNameValue().isBlank()) {
            int matched = findByName(in.selectNameValue(), occ, names);
            if (matched >= 0) {
                return matched;
            }
            return curr;
        }
        if (in.selectIndexConnected()) {
            return clampIndex(in.selectIndexValue());
        }
        return curr;
    }

    private static int stepOccupied(int curr, int delta, boolean skipEmpty, boolean[] occ) {
        int fallback = Math.floorMod(curr + delta, SLOT_COUNT);
        if (!skipEmpty || occ == null || occ.length == 0) {
            return fallback;
        }
        for (int step = 1; step <= SLOT_COUNT; step++) {
            int candidate = Math.floorMod(curr + delta * step, SLOT_COUNT);
            if (candidate < occ.length && occ[candidate]) {
                return candidate;
            }
        }
        return fallback;
    }

    /** Case-insensitive exact match on occupied slots, falling back to prefix match. */
    public static int findByName(String query, boolean[] occ, String[] names) {
        if (query == null || query.isBlank() || names == null) {
            return -1;
        }
        String needle = query.trim().toLowerCase(Locale.ROOT);
        int cap = Math.min(SLOT_COUNT, names.length);
        int prefixHit = -1;
        for (int i = 0; i < cap; i++) {
            boolean occupied = occ == null || (i < occ.length && occ[i]);
            if (!occupied) {
                continue;
            }
            String slotName = names[i];
            if (slotName == null || slotName.isBlank()) {
                continue;
            }
            String lower = slotName.trim().toLowerCase(Locale.ROOT);
            if (lower.equals(needle)) {
                return i;
            }
            if (prefixHit < 0 && lower.startsWith(needle)) {
                prefixHit = i;
            }
        }
        return prefixHit;
    }

    /** Target visual drum angle (degrees in {@code [0, 360)}) for {@code activeIndex}. */
    public static double drumTargetAngleDeg(int activeIndex) {
        return Math.floorMod(activeIndex, SLOT_COUNT) * DEGREES_PER_SLOT;
    }

    /**
     * Advances {@code currentDeg} toward {@code targetDeg} along the shortest arc (at most
     * {@code maxStepDeg}), returning a normalized angle in {@code [0, 360)}.
     */
    public static double stepDrumAngleDeg(double currentDeg, double targetDeg, double maxStepDeg) {
        double curr = normalize360(currentDeg);
        double targ = normalize360(targetDeg);
        double step = Math.max(0.0, Double.isFinite(maxStepDeg) ? maxStepDeg : 0.0);

        double diff = targ - curr;
        if (diff > 180.0) {
            diff -= 360.0;
        } else if (diff < -180.0) {
            diff += 360.0;
        }
        if (Math.abs(diff) <= step) {
            return targ;
        }
        return normalize360(curr + Math.copySign(step, diff));
    }

    private static double normalize360(double deg) {
        if (!Double.isFinite(deg)) {
            return 0.0;
        }
        double mod = deg % 360.0;
        return mod < 0.0 ? mod + 360.0 : mod;
    }
}
