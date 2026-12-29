package com.exotria.createbrasswire.core.sable;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java 3D orientation math for Sable sublevels and moving contraptions.
 *
 * <p>Uses a right-handed Y-up coordinate frame with intrinsic Y-X-Z (yaw, pitch, roll)
 * Euler decomposition, sanitizing NaN/Inf values and handling pitch gimbal lock cleanly.
 */
public final class OrientationMath {

    private static final double EPSILON = 1e-12;
    private static final double GIMBAL_THRESHOLD = 1.0 - 1e-6;

    private OrientationMath() {}

    /**
     * Extracted orientation angles in degrees.
     *
     * @param pitchDeg   Pitch in [-90, +90] degrees (rotation around local +X)
     * @param yawDeg     Yaw in [-180, +180] degrees (rotation around +Y)
     * @param rollDeg    Roll in [-180, +180] degrees (rotation around local +Z)
     * @param headingDeg Compass heading in [0, 360) degrees derived from yaw
     */
    public record EulerAngles(double pitchDeg, double yawDeg, double rollDeg, double headingDeg) {
        public static final EulerAngles ZERO = new EulerAngles(0.0, 0.0, 0.0, 0.0);
    }

    /**
     * Converts a quaternion {@code (x, y, z, w)} into intrinsic Y-X-Z Euler angles in degrees.
     */
    public static EulerAngles fromQuaternion(double x, double y, double z, double w) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(w)) {
            return EulerAngles.ZERO;
        }
        double lenSq = x * x + y * y + z * z + w * w;
        if (lenSq < EPSILON) {
            return EulerAngles.ZERO;
        }
        double invLen = 1.0 / Math.sqrt(lenSq);
        double qx = x * invLen;
        double qy = y * invLen;
        double qz = z * invLen;
        double qw = w * invLen;

        // Rotation matrix elements for R = Ry(yaw) * Rx(pitch) * Rz(roll)
        double r00 = 1.0 - 2.0 * (qy * qy + qz * qz);
        double r02 = 2.0 * (qx * qz + qw * qy);
        double r10 = 2.0 * (qx * qy + qw * qz);
        double r11 = 1.0 - 2.0 * (qx * qx + qz * qz);
        double r12 = 2.0 * (qy * qz - qw * qx);
        double r20 = 2.0 * (qx * qz - qw * qy);
        double r22 = 1.0 - 2.0 * (qx * qx + qy * qy);

        double sinPitch = clamp(-r12, -1.0, 1.0);
        double pitchRad = Math.asin(sinPitch);
        double yawRad;
        double rollRad;

        if (Math.abs(sinPitch) < GIMBAL_THRESHOLD) {
            yawRad = Math.atan2(r02, r22);
            rollRad = Math.atan2(r10, r11);
        } else {
            // Gimbal lock at +/- 90 deg pitch: keep roll at 0 and fold remaining twist into yaw
            yawRad = Math.atan2(-r20, r00);
            rollRad = 0.0;
        }

        double pitchDeg = cleanZero(Math.toDegrees(pitchRad));
        double yawDeg = cleanZero(Math.toDegrees(yawRad));
        double rollDeg = cleanZero(Math.toDegrees(rollRad));
        double headingDeg = normalizeHeading(yawDeg);

        return new EulerAngles(pitchDeg, yawDeg, rollDeg, headingDeg);
    }

    /**
     * Extracts intrinsic Y-X-Z Euler angles in degrees from three rotated orthonormal basis vectors
     * ({@code right = R*(1,0,0)}, {@code up = R*(0,1,0)}, {@code forward = R*(0,0,1)}).
     *
     * <p>Ideal for Create {@code AbstractContraptionEntity.applyRotation} where any contraption
     * (bearing, train, minecart, elevator) can rotate basis vectors directly.
     */
    public static EulerAngles fromBasis(Vec3d right, Vec3d up, Vec3d forward) {
        if (right == null || up == null || forward == null) {
            return EulerAngles.ZERO;
        }
        double r00 = right.x();
        double r10 = right.y();
        double r20 = right.z();
        double r11 = up.y();
        double r02 = forward.x();
        double r12 = forward.y();
        double r22 = forward.z();

        if (!Double.isFinite(r00) || !Double.isFinite(r10) || !Double.isFinite(r20)
                || !Double.isFinite(r11) || !Double.isFinite(r02) || !Double.isFinite(r12) || !Double.isFinite(r22)) {
            return EulerAngles.ZERO;
        }

        double sinPitch = clamp(-r12, -1.0, 1.0);
        double pitchRad = Math.asin(sinPitch);
        double yawRad;
        double rollRad;

        if (Math.abs(sinPitch) < GIMBAL_THRESHOLD) {
            yawRad = Math.atan2(r02, r22);
            rollRad = Math.atan2(r10, r11);
        } else {
            yawRad = Math.atan2(-r20, r00);
            rollRad = 0.0;
        }

        double pitchDeg = cleanZero(Math.toDegrees(pitchRad));
        double yawDeg = cleanZero(Math.toDegrees(yawRad));
        double rollDeg = cleanZero(Math.toDegrees(rollRad));
        double headingDeg = normalizeHeading(yawDeg);

        return new EulerAngles(pitchDeg, yawDeg, rollDeg, headingDeg);
    }

    /**
     * Estimates world-space angular velocity (degrees/sec) from two consecutive quaternions
     * separated by {@code ticksElapsed} game ticks (at 20 TPS).
     */
    public static Vec3d angularVelocityDegPerSec(
            double lx, double ly, double lz, double lw,
            double cx, double cy, double cz, double cw,
            double ticksElapsed
    ) {
        if (ticksElapsed <= 0.0 || !Double.isFinite(ticksElapsed)) {
            return Vec3d.ZERO;
        }
        if (!Double.isFinite(lx) || !Double.isFinite(ly) || !Double.isFinite(lz) || !Double.isFinite(lw)
                || !Double.isFinite(cx) || !Double.isFinite(cy) || !Double.isFinite(cz) || !Double.isFinite(cw)) {
            return Vec3d.ZERO;
        }
        double lLenSq = lx * lx + ly * ly + lz * lz + lw * lw;
        double cLenSq = cx * cx + cy * cy + cz * cz + cw * cw;
        if (lLenSq < EPSILON || cLenSq < EPSILON) {
            return Vec3d.ZERO;
        }
        double invL = 1.0 / Math.sqrt(lLenSq);
        double invC = 1.0 / Math.sqrt(cLenSq);
        // Conjugate of normalized last quaternion
        double ax = -lx * invL, ay = -ly * invL, az = -lz * invL, aw = lw * invL;
        double bx = cx * invC, by = cy * invC, bz = cz * invC, bw = cw * invC;

        // dq = current * conjugate(last)
        double dx = bw * ax + bx * aw + by * az - bz * ay;
        double dy = bw * ay - bx * az + by * aw + bz * ax;
        double dz = bw * az + bx * ay - by * ax + bz * aw;
        double dw = bw * aw - bx * ax - by * ay - bz * az;

        if (dw < 0.0) {
            dx = -dx;
            dy = -dy;
            dz = -dz;
            dw = -dw;
        }
        double sinHalf = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (sinHalf < 1e-9) {
            return Vec3d.ZERO;
        }
        double angleDeg = Math.toDegrees(2.0 * Math.atan2(sinHalf, clamp(dw, -1.0, 1.0)));
        double degPerSec = angleDeg * (20.0 / ticksElapsed);
        double scale = degPerSec / sinHalf;
        return new Vec3d(cleanZero(dx * scale), cleanZero(dy * scale), cleanZero(dz * scale));
    }

    /**
     * Normalizes any angle in degrees into the half-open interval {@code [0, 360)}.
     */
    public static double normalizeHeading(double deg) {
        if (!Double.isFinite(deg)) {
            return 0.0;
        }
        double m = deg % 360.0;
        if (m < 0.0) {
            m += 360.0;
        }
        if (m >= 360.0 || Math.abs(m) < 1e-9) {
            return 0.0;
        }
        return cleanZero(m);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static double cleanZero(double v) {
        return Math.abs(v) < 1e-9 ? 0.0 : v;
    }
}
