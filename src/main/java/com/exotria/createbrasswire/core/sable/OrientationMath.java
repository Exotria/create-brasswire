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
     * Computes body-frame angular velocity {@code (PitchRate, YawRate, RollRate)} in degrees/sec
     * from two consecutive quaternions via {@code dq_body = conj(last) * current}, eliminating
     * Euler {@code ±180°} wrap spikes for clean PID flight damping.
     */
    public static Vec3d bodyAngularVelocityDegPerSec(
            double lx, double ly, double lz, double lw,
            double cx, double cy, double cz, double cw,
            double ticksElapsed
    ) {
        if (ticksElapsed <= 0.0 || !Double.isFinite(ticksElapsed)) {
            return Vec3d.ZERO;
        }
        Quat lastQ = Quat.normalized(lx, ly, lz, lw);
        Quat currQ = Quat.normalized(cx, cy, cz, cw);
        ShortestArcDelta delta = shortestArcDelta(lastQ, currQ);
        double rate = 20.0 / ticksElapsed;
        Vec3d ld = delta.localDeltaDeg();
        return new Vec3d(cleanZero(ld.x() * rate), cleanZero(ld.y() * rate), cleanZero(ld.z() * rate));
    }

    /**
     * Rotates a world-space vector into the ship/contraption body frame {@code (Right, Up, Forward)}.
     */
    public static Vec3d worldVectorToLocal(double qx, double qy, double qz, double qw, Vec3d worldVec) {
        return Quat.normalized(qx, qy, qz, qw).inverseRotate(worldVec);
    }

    /**
     * Rotates a world-space vector into the ship/contraption body frame using Euler orientation.
     */
    public static Vec3d worldVectorToLocal(EulerAngles angles, Vec3d worldVec) {
        if (angles == null) {
            return worldVec == null ? Vec3d.ZERO : worldVec;
        }
        return fromEuler(angles.pitchDeg(), angles.yawDeg(), angles.rollDeg()).inverseRotate(worldVec);
    }

    /**
     * Unit quaternion {@code (x, y, z, w)} for gimbal-lock-free 3D rotations matching
     * {@link OrientationMath}'s intrinsic Y-X-Z (yaw, pitch, roll) convention.
     */
    public record Quat(double x, double y, double z, double w) {
        public static final Quat IDENTITY = new Quat(0.0, 0.0, 0.0, 1.0);

        public static Quat normalized(double x, double y, double z, double w) {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(w)) {
                return IDENTITY;
            }
            double lenSq = x * x + y * y + z * z + w * w;
            if (lenSq < EPSILON) {
                return IDENTITY;
            }
            double inv = 1.0 / Math.sqrt(lenSq);
            return new Quat(x * inv, y * inv, z * inv, w * inv);
        }

        public Quat conjugate() {
            return new Quat(-x, -y, -z, w);
        }

        public Quat multiply(Quat o) {
            if (o == null) {
                return this;
            }
            return normalized(
                    w * o.x + x * o.w + y * o.z - z * o.y,
                    w * o.y - x * o.z + y * o.w + z * o.x,
                    w * o.z + x * o.y - y * o.x + z * o.w,
                    w * o.w - x * o.x - y * o.y - z * o.z
            );
        }

        /**
         * Rotates vector {@code v} from local space into world space via this unit quaternion.
         */
        public Vec3d rotate(Vec3d v) {
            if (v == null) {
                return Vec3d.ZERO;
            }
            double vx = Double.isFinite(v.x()) ? v.x() : 0.0;
            double vy = Double.isFinite(v.y()) ? v.y() : 0.0;
            double vz = Double.isFinite(v.z()) ? v.z() : 0.0;
            double tx = 2.0 * (y * vz - z * vy);
            double ty = 2.0 * (z * vx - x * vz);
            double tz = 2.0 * (x * vy - y * vx);
            double rx = vx + w * tx + (y * tz - z * ty);
            double ry = vy + w * ty + (z * tx - x * tz);
            double rz = vz + w * tz + (x * ty - y * tx);
            return new Vec3d(cleanZero(rx), cleanZero(ry), cleanZero(rz));
        }

        /**
         * Rotates vector {@code v} from world space into this frame's local space (inverse rotation).
         */
        public Vec3d inverseRotate(Vec3d v) {
            return conjugate().rotate(v);
        }

        public EulerAngles toEuler() {
            return OrientationMath.fromQuaternion(x, y, z, w);
        }
    }

    /**
     * Shortest-arc rotation delta from a current orientation to a target orientation.
     *
     * @param localDeltaDeg Axis-angle delta expressed in the current frame's local axes
     *                      {@code (PitchErr, YawErr, RollErr)} in degrees for direct gyro/PID torque control
     * @param angleDeg      Total shortest-arc rotation magnitude in {@code [0, 180]} degrees
     */
    public record ShortestArcDelta(Vec3d localDeltaDeg, double angleDeg) {
        public static final ShortestArcDelta ZERO = new ShortestArcDelta(Vec3d.ZERO, 0.0);
    }

    /**
     * Builds a unit quaternion for intrinsic Y-X-Z rotation {@code R = Ry(yaw) * Rx(pitch) * Rz(roll)}.
     */
    public static Quat fromEuler(double pitchDeg, double yawDeg, double rollDeg) {
        double p = Double.isFinite(pitchDeg) ? Math.toRadians(pitchDeg) * 0.5 : 0.0;
        double y = Double.isFinite(yawDeg) ? Math.toRadians(yawDeg) * 0.5 : 0.0;
        double r = Double.isFinite(rollDeg) ? Math.toRadians(rollDeg) * 0.5 : 0.0;

        double sp = Math.sin(p), cp = Math.cos(p);
        double sy = Math.sin(y), cy = Math.cos(y);
        double sr = Math.sin(r), cr = Math.cos(r);

        // q = qy * qx * qz
        double qx = cy * sp * cr + sy * cp * sr;
        double qy = sy * cp * cr - cy * sp * sr;
        double qz = cy * cp * sr - sy * sp * cr;
        double qw = cy * cp * cr + sy * sp * sr;
        return Quat.normalized(qx, qy, qz, qw);
    }

    /**
     * Computes the gimbal-lock-free shortest-arc rotation delta from {@code current} to {@code target}.
     */
    public static ShortestArcDelta shortestArcDelta(Quat current, Quat target) {
        Quat c = current == null ? Quat.IDENTITY : current;
        Quat t = target == null ? Quat.IDENTITY : target;
        // Local delta satisfies c * dq = t  =>  dq = conj(c) * t
        Quat dq = c.conjugate().multiply(t);
        double dx = dq.x(), dy = dq.y(), dz = dq.z(), dw = dq.w();
        if (dw < 0.0) {
            dx = -dx;
            dy = -dy;
            dz = -dz;
            dw = -dw;
        }
        double sinHalf = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (sinHalf < 1e-9) {
            return ShortestArcDelta.ZERO;
        }
        double angleDeg = cleanZero(Math.toDegrees(2.0 * Math.atan2(sinHalf, clamp(dw, -1.0, 1.0))));
        double scale = angleDeg / sinHalf;
        Vec3d localDelta = new Vec3d(cleanZero(dx * scale), cleanZero(dy * scale), cleanZero(dz * scale));
        return new ShortestArcDelta(localDelta, angleDeg);
    }

    /**
     * Shortest-arc spherical linear interpolation (Slerp) between {@code a} and {@code b},
     * clamping {@code t} into {@code [0, 1]}.
     */
    public static Quat slerp(Quat a, Quat b, double t) {
        Quat qa = a == null ? Quat.IDENTITY : a;
        Quat qb = b == null ? Quat.IDENTITY : b;
        double alpha = Double.isFinite(t) ? clamp(t, 0.0, 1.0) : 0.0;

        double bx = qb.x(), by = qb.y(), bz = qb.z(), bw = qb.w();
        double dot = qa.x() * bx + qa.y() * by + qa.z() * bz + qa.w() * bw;
        if (dot < 0.0) {
            dot = -dot;
            bx = -bx;
            by = -by;
            bz = -bz;
            bw = -bw;
        }
        if (dot > 0.9995) {
            return Quat.normalized(
                    qa.x() + alpha * (bx - qa.x()),
                    qa.y() + alpha * (by - qa.y()),
                    qa.z() + alpha * (bz - qa.z()),
                    qa.w() + alpha * (bw - qa.w())
            );
        }
        double theta = Math.acos(clamp(dot, -1.0, 1.0));
        double sinTheta = Math.sin(theta);
        double w0 = Math.sin((1.0 - alpha) * theta) / sinTheta;
        double w1 = Math.sin(alpha * theta) / sinTheta;
        return Quat.normalized(
                w0 * qa.x() + w1 * bx,
                w0 * qa.y() + w1 * by,
                w0 * qa.z() + w1 * bz,
                w0 * qa.w() + w1 * bw
        );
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
