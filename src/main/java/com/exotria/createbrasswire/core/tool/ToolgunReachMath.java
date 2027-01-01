package com.exotria.createbrasswire.core.tool;

/**
 * Pure-Java range scaling and cardinal direction math for the Tier 3 {@code Toolgun Precision Lens}.
 */
public final class ToolgunReachMath {

    public static final double PRECISION_LENS_MULTIPLIER = 2.0;
    public static final double MAX_TOOL_REACH = 64.0;
    public static final double MAX_WIRE_LENGTH = 128.0;

    private static final String[] COMPASS_8 = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private ToolgunReachMath() {}

    /** Doubles Toolgun interaction reach when the Precision Lens is installed (clamped safely). */
    public static double effectiveToolReach(double baseReach, boolean hasPrecisionLens) {
        double safe = (Double.isFinite(baseReach) && baseReach > 0.0) ? baseReach : 10.0;
        double scaled = hasPrecisionLens ? safe * PRECISION_LENS_MULTIPLIER : safe;
        return Math.min(MAX_TOOL_REACH, scaled);
    }

    /** Doubles maximum physical wire span length when the Precision Lens is installed (clamped safely). */
    public static double effectiveWireLength(double baseMaxLength, boolean hasPrecisionLens) {
        double safe = (Double.isFinite(baseMaxLength) && baseMaxLength > 0.0) ? baseMaxLength : 32.0;
        double scaled = hasPrecisionLens ? safe * PRECISION_LENS_MULTIPLIER : safe;
        return Math.min(MAX_WIRE_LENGTH, scaled);
    }

    /** Converts horizontal delta {@code (dx, dz)} into an 8-point compass bearing ({@code N..NW}). */
    public static String compassBearing(double dx, double dz) {
        if (!Double.isFinite(dx) || !Double.isFinite(dz) || Math.hypot(dx, dz) < 1.0e-6) {
            return "HERE";
        }
        // Minecraft: -Z is North (0 deg), +X is East (90 deg), +Z is South (180 deg), -X is West (270 deg)
        double deg = Math.toDegrees(Math.atan2(dx, -dz));
        if (deg < 0.0) {
            deg += 360.0;
        }
        int octant = (int) Math.floor((deg + 22.5) / 45.0) & 7;
        return COMPASS_8[octant];
    }
}
