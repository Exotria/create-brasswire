package com.exotria.createbrasswire.core.port;

/**
 * Pure-Java wire catenary sag and LOD subdivision math shared by level and contraption wire
 * renderers.
 *
 * <p>Guarantees that Taut mode ({@code sag <= 0.02f}) ALWAYS produces a razor-straight 1-segment
 * line (even on same-block jumpers), while Slight and Normal Catenary produce clearly distinct
 * curves without dipping floor-mounted jumpers into the floor block.
 */
public final class WireCurveMath {

    /** Default tool sag setting: Taut (Straight). */
    public static final float DEFAULT_SAG = 0.0f;

    public static final float TAUT_THRESHOLD = 0.02f;

    private WireCurveMath() {}

    /**
     * Computes vertical midpoint displacement (positive = downward gravity sag, negative = upward
     * arch on floor-mounted same-block jumpers so cables clear the floor surface).
     */
    public static double computeVerticalBend(double dist, float sag, boolean floorJumper) {
        if (!Float.isFinite(sag) || sag <= TAUT_THRESHOLD || !Double.isFinite(dist) || dist < 1e-5) {
            return 0.0;
        }
        if (floorJumper) {
            return -0.08 * sag;
        }
        if (dist < 0.20) {
            return 0.0;
        }
        return Math.min(1.8, Math.max(0.06, dist * 0.14)) * sag;
    }

    public static int chooseLodSegments(double camDistSqr) {
        if (camDistSqr < 16.0 * 16.0) {
            return 10;
        }
        if (camDistSqr < 24.0 * 24.0) {
            return 6;
        }
        return 3;
    }

    public static int chooseSegmentSubdivisions(
            double dist,
            float sag,
            double camDistSqr,
            boolean floorJumper,
            boolean routedMultiSegment
    ) {
        if (!Float.isFinite(sag) || sag <= TAUT_THRESHOLD) {
            return 1;
        }
        if (floorJumper) {
            return 6;
        }
        if (!Double.isFinite(dist) || dist < 0.20) {
            return 1;
        }
        int base = chooseLodSegments(camDistSqr);
        return routedMultiSegment ? Math.max(2, Math.min(5, base / 2)) : base;
    }
}
