package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Shared pure-Java math for {@code Ranger + Laser 2.0} ({@code brass_ranger}) and the socketed
 * {@code Brass Gimbal Aimer} ({@code brass_gimbal_aimer}).
 */
public final class RangerGimbalMath {

    public static final double MIN_RANGE = 1.0;
    public static final double MAX_RANGE = 128.0;
    public static final double DEFAULT_RANGE = 64.0;

    public static final double MAX_LATERAL_OFFSET = 0.45;
    public static final double MAX_PEEK_EXTENSION = 0.95; // [-0.45, +0.45] + up to +0.50 peek out mount face
    public static final double DEFAULT_SLEW_DEG_PER_TICK = 12.0; // 240 deg/s crisp mechanical slew
    public static final double ON_TARGET_TOLERANCE_DEG = 0.75;

    public static final int[] LASER_COLORS_RGB = {
            0xFF3848, // 0: Crimson Ruby
            0x38F288, // 1: Signal Emerald
            0x48E8F4, // 2: Phosphor Cyan
            0xFFB838, // 3: Brass Amber
            0xC468FF, // 4: Resonance Violet
            0xF4F8FF, // 5: Crisp Ivory
            0x4888FF, // 6: Cobalt Blue
            0xFF68B4  // 7: Magenta Rose
    };

    private RangerGimbalMath() {}

    public static double clampRange(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_RANGE;
        }
        return Math.max(MIN_RANGE, Math.min(MAX_RANGE, raw));
    }

    public static int clampLaserColorIndex(double raw) {
        if (!Double.isFinite(raw)) {
            return 0;
        }
        return Math.floorMod((int) Math.rint(raw), LASER_COLORS_RGB.length);
    }

    public static int laserRgbForIndex(int index) {
        return LASER_COLORS_RGB[Math.floorMod(index, LASER_COLORS_RGB.length)];
    }

    public static double clampYawDeg(double raw) {
        if (!Double.isFinite(raw)) {
            return 0.0;
        }
        double wrapped = ((raw + 180.0) % 360.0 + 360.0) % 360.0 - 180.0;
        return wrapped;
    }

    public static double clampPitchDeg(double raw) {
        if (!Double.isFinite(raw)) {
            return 0.0;
        }
        return Math.max(-90.0, Math.min(90.0, raw));
    }

    public static double clampRollDeg(double raw) {
        return clampYawDeg(raw);
    }

    /** Shortest signed angular delta {@code target - current} in {@code [-180, 180]}. */
    public static double shortestAngleDeltaDeg(double currentDeg, double targetDeg) {
        return clampYawDeg(targetDeg - currentDeg);
    }

    /** Smoothly slews {@code currentDeg} toward {@code targetDeg} along the shortest arc. */
    public static double slewAngleDeg(double currentDeg, double targetDeg, double maxStepDeg) {
        double delta = shortestAngleDeltaDeg(currentDeg, targetDeg);
        double step = Math.max(0.1, maxStepDeg);
        if (Math.abs(delta) <= step) {
            return clampYawDeg(targetDeg);
        }
        return clampYawDeg(currentDeg + Math.copySign(step, delta));
    }

    /** Smoothly slews pitch (clamped {@code [-90, 90]} without wraparound). */
    public static double slewPitchDeg(double currentDeg, double targetDeg, double maxStepDeg) {
        double clampedTarget = clampPitchDeg(targetDeg);
        double delta = clampedTarget - currentDeg;
        double step = Math.max(0.1, maxStepDeg);
        if (Math.abs(delta) <= step) {
            return clampedTarget;
        }
        return clampPitchDeg(currentDeg + Math.copySign(step, delta));
    }

    /**
     * Clamps a gimbal pantograph {@code Offset (Vec3)} so lateral axes stay inside
     * {@code [-0.45, +0.45]} while the open mounting-face normal may extend up to {@code +0.95}
     * (recessed hull peek clearance).
     */
    public static Vec3d clampGimbalOffset(Vec3d raw, Vec3d openFaceNormal) {
        if (raw == null) {
            return Vec3d.ZERO;
        }
        Vec3d n = openFaceNormal == null ? new Vec3d(0, 1, 0) : openFaceNormal;
        double x = clampAxis(raw.x(), n.x());
        double y = clampAxis(raw.y(), n.y());
        double z = clampAxis(raw.z(), n.z());
        return new Vec3d(x, y, z);
    }

    private static double clampAxis(double val, double faceNormalComponent) {
        double safe = Double.isFinite(val) ? val : 0.0;
        double min = faceNormalComponent < -0.5 ? -MAX_PEEK_EXTENSION : -MAX_LATERAL_OFFSET;
        double max = faceNormalComponent > 0.5 ? MAX_PEEK_EXTENSION : MAX_LATERAL_OFFSET;
        return Math.max(min, Math.min(max, safe));
    }

    /**
     * Computes a unit aiming direction vector from mount-local orthonormal basis
     * ({@code forwardAxis}, {@code rightAxis}, {@code upAxis}) and mount-local
     * {@code yawDeg} (positive = right/clockwise around {@code upAxis}) and
     * {@code pitchDeg} (positive = up toward {@code upAxis}).
     */
    public static Vec3d aimDirectionFromMountAngles(
            Vec3d forwardAxis,
            Vec3d rightAxis,
            Vec3d upAxis,
            double pitchDeg,
            double yawDeg
    ) {
        double yawRad = Math.toRadians(clampYawDeg(yawDeg));
        double pitchRad = Math.toRadians(clampPitchDeg(pitchDeg));

        double cy = Math.cos(yawRad);
        double sy = Math.sin(yawRad);
        double cp = Math.cos(pitchRad);
        double sp = Math.sin(pitchRad);

        // Horizontal rotated forward = forward*cos(yaw) + right*sin(yaw)
        double hx = forwardAxis.x() * cy + rightAxis.x() * sy;
        double hy = forwardAxis.y() * cy + rightAxis.y() * sy;
        double hz = forwardAxis.z() * cy + rightAxis.z() * sy;

        // Pitch toward upAxis: dir = h*cos(pitch) + up*sin(pitch)
        double dx = hx * cp + upAxis.x() * sp;
        double dy = hy * cp + upAxis.y() * sp;
        double dz = hz * cp + upAxis.z() * sp;

        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) {
            return forwardAxis;
        }
        return new Vec3d(dx / len, dy / len, dz / len);
    }

    public static boolean isOnTarget(
            double curPitch, double targetPitch,
            double curYaw, double targetYaw,
            double curRoll, double targetRoll
    ) {
        return Math.abs(clampPitchDeg(targetPitch) - curPitch) <= ON_TARGET_TOLERANCE_DEG
                && Math.abs(shortestAngleDeltaDeg(curYaw, targetYaw)) <= ON_TARGET_TOLERANCE_DEG
                && Math.abs(shortestAngleDeltaDeg(curRoll, targetRoll)) <= ON_TARGET_TOLERANCE_DEG;
    }
}
