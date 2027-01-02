package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java navigation vector, bearing, and distance math for the 3x3
 * {@code GPS / Compass Navigation Chip} ({@code chip:gps_compass}).
 */
public final class GpsNavigationMath {

    public record NavSolution(
            boolean valid,
            Vec3d targetPos,
            Vec3d unitDirection,
            double headingDeg,
            double distance
    ) {
        public static final NavSolution INVALID = new NavSolution(false, Vec3d.ZERO, Vec3d.ZERO, 0.0, 0.0);
    }

    private GpsNavigationMath() {}

    /**
     * Computes unit direction, compass heading ({@code 0 = North (-Z), 90 = East (+X),
     * 180 = South (+Z), 270 = West (-X)}), and Euclidean distance from {@code myPos} to
     * {@code targetPos}.
     */
    public static NavSolution solve(Vec3d myPos, Vec3d targetPos, boolean hasTarget) {
        if (!hasTarget || myPos == null || targetPos == null) {
            return NavSolution.INVALID;
        }
        double dx = targetPos.x() - myPos.x();
        double dy = targetPos.y() - myPos.y();
        double dz = targetPos.z() - myPos.z();
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) {
            return NavSolution.INVALID;
        }
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 1e-6) {
            return new NavSolution(true, targetPos, Vec3d.ZERO, 0.0, 0.0);
        }
        Vec3d dir = new Vec3d(dx / dist, dy / dist, dz / dist);
        // Compass heading: North (-Z) = 0 deg, East (+X) = 90 deg, South (+Z) = 180 deg, West (-X) = 270 deg
        double heading = OrientationMath.normalizeHeading(Math.toDegrees(Math.atan2(dx, -dz)));
        return new NavSolution(true, targetPos, dir, heading, dist);
    }
}
