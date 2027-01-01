package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.Locale;

/**
 * Pure-Java 3D measurement math for the Brass Toolgun's Measuring Stick / Ruler sub-tool.
 *
 * <p>Computes exact Euclidean distance, {@code (dX, dY, dZ)} delta vector, horizontal distance,
 * and Minecraft-convention {@code pitch} / {@code yaw} angles in degrees from Point A to Point B.
 */
public final class ToolgunRulerMath {

    private ToolgunRulerMath() {}

    public record Measurement(
            Vec3d pointA,
            Vec3d pointB,
            Vec3d delta,
            double distance,
            double horizontalDistance,
            double pitchDeg,
            double yawDeg
    ) {
        /** Vector {@code (pitchDeg, yawDeg, 0)} suitable for pasting into a Constant / PID / Holo chip. */
        public Vec3d pitchYawVector() {
            return new Vec3d(round3(pitchDeg), round3(yawDeg), 0.0);
        }

        /** Rounded delta vector {@code (dX, dY, dZ)} for clean Constant Value chip pasting. */
        public Vec3d roundedDelta() {
            return new Vec3d(round3(delta.x()), round3(delta.y()), round3(delta.z()));
        }

        /** Rounded Euclidean distance (3 decimal places). */
        public double roundedDistance() {
            return round3(distance);
        }
    }

    /**
     * Computes exact measurement metrics from {@code rawA} to {@code rawB}.
     *
     * <p>Angles follow Minecraft's entity look convention:
     * <ul>
     *     <li>{@code yawDeg}: {@code 0° = South (+Z)}, {@code -90° = East (+X)},
     *         {@code +90° = West (-X)}, {@code ±180° = North (-Z)}, wrapped to {@code (-180, 180]}.</li>
     *     <li>{@code pitchDeg}: {@code -90° = straight up (+Y)}, {@code 0° = horizontal},
     *         {@code +90° = straight down (-Y)}.</li>
     * </ul>
     */
    public static Measurement measure(Vec3d rawA, Vec3d rawB) {
        Vec3d a = sanitize(rawA);
        Vec3d b = sanitize(rawB);
        double dx = b.x() - a.x();
        double dy = b.y() - a.y();
        double dz = b.z() - a.z();
        double horiz = Math.hypot(dx, dz);
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

        double yawDeg = 0.0;
        double pitchDeg = 0.0;
        if (dist > 1.0e-9) {
            if (horiz > 1.0e-9) {
                yawDeg = wrapDegrees(Math.toDegrees(Math.atan2(-dx, dz)));
            }
            pitchDeg = Math.toDegrees(-Math.atan2(dy, horiz));
        }

        return new Measurement(
                a,
                b,
                new Vec3d(dx, dy, dz),
                dist,
                horiz,
                normalizeZero(pitchDeg),
                normalizeZero(yawDeg)
        );
    }

    public static String formatCompact(Measurement m) {
        if (m == null) {
            return "";
        }
        return String.format(
                Locale.ROOT,
                "%.2fm | d(%.2f, %.2f, %.2f) | P:%.1f° Y:%.1f°",
                m.distance(),
                m.delta().x(), m.delta().y(), m.delta().z(),
                m.pitchDeg(), m.yawDeg()
        );
    }

    private static Vec3d sanitize(Vec3d v) {
        if (v == null) {
            return Vec3d.ZERO;
        }
        double x = Double.isFinite(v.x()) ? v.x() : 0.0;
        double y = Double.isFinite(v.y()) ? v.y() : 0.0;
        double z = Double.isFinite(v.z()) ? v.z() : 0.0;
        return new Vec3d(x, y, z);
    }

    private static double wrapDegrees(double deg) {
        double wrapped = deg % 360.0;
        if (wrapped > 180.0) {
            wrapped -= 360.0;
        } else if (wrapped <= -180.0) {
            wrapped += 360.0;
        }
        return wrapped;
    }

    private static double normalizeZero(double v) {
        return Math.abs(v) < 1.0e-9 ? 0.0 : v;
    }

    private static double round3(double v) {
        if (!Double.isFinite(v)) {
            return 0.0;
        }
        return Math.round(v * 1000.0) / 1000.0;
    }
}
