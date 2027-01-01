package com.exotria.createbrasswire.core.tool;

/**
 * Pure-Java polar geometry helper for the Brass Toolgun's N-sector Radial Mode Wheel.
 *
 * <p>Sector 0 is always centered straight up ({@code -90°} in screen coordinates, where {@code +Y}
 * points downward) and subsequent sectors proceed clockwise. This guarantees intuitive cardinal
 * ergonomics for 2-mode (Up / Down), 4-mode (Up / Right / Down / Left), and 6–8 mode wheels.
 */
public final class RadialWheelMath {

    private RadialWheelMath() {}

    /**
     * Picks the sector index {@code [0, sectorCount)} for a cursor offset {@code (dx, dy)} from the
     * wheel center in screen space ({@code +X} right, {@code +Y} down).
     *
     * @return sector index, or {@code -1} if inside {@code innerDeadzoneRadius} or invalid inputs
     */
    public static int pickSector(double dx, double dy, double innerDeadzoneRadius, int sectorCount) {
        if (sectorCount <= 0 || !Double.isFinite(dx) || !Double.isFinite(dy)) {
            return -1;
        }
        double deadzone = Math.max(0.0, Double.isFinite(innerDeadzoneRadius) ? innerDeadzoneRadius : 0.0);
        if (dx * dx + dy * dy < deadzone * deadzone) {
            return -1;
        }
        if (sectorCount == 1) {
            return 0;
        }
        // Convert screen-space (dx, dy) into clockwise angle starting from straight up (0 = -Y, pi/2 = +X)
        double clockwiseFromTop = Math.atan2(dx, -dy);
        if (clockwiseFromTop < 0.0) {
            clockwiseFromTop += Math.PI * 2.0;
        }
        double sectorArc = (Math.PI * 2.0) / sectorCount;
        // Shift by half a sector so sector 0 straddles straight up symmetrically
        double shifted = (clockwiseFromTop + sectorArc * 0.5) % (Math.PI * 2.0);
        int idx = (int) Math.floor(shifted / sectorArc);
        return Math.max(0, Math.min(sectorCount - 1, idx));
    }

    /**
     * Returns the center angle (in standard screen-space radians, {@code 0 = +X}, {@code -pi/2 = -Y})
     * for sector {@code index} out of {@code sectorCount}.
     */
    public static double sectorCenterAngleRad(int index, int sectorCount) {
        if (sectorCount <= 0) {
            return -Math.PI * 0.5;
        }
        int wrapped = Math.floorMod(index, sectorCount);
        double sectorArc = (Math.PI * 2.0) / sectorCount;
        return -Math.PI * 0.5 + wrapped * sectorArc;
    }

    /**
     * Returns the screen-space {@code (x, y)} center point of a sector's label/badge at {@code radius}
     * from {@code (centerX, centerY)}.
     */
    public static double[] sectorLabelPoint(
            double centerX,
            double centerY,
            double radius,
            int index,
            int sectorCount
    ) {
        double angle = sectorCenterAngleRad(index, sectorCount);
        return new double[] {
                centerX + Math.cos(angle) * radius,
                centerY + Math.sin(angle) * radius
        };
    }
}
