package com.exotria.createbrasswire.core.sable;

import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

/**
 * Pure-Java rigid-body coordinate-frame transform between a local sublevel frame (e.g. a Sable
 * or Aeronautics vehicle sublevel) and its host world space.
 *
 * <p>Stores a paired anchor ({@code localAnchor} ↔ {@code worldAnchor}) and a unit quaternion
 * {@code (qx, qy, qz, qw)} rotating local directions into world space:
 * <ul>
 *   <li>{@code worldPoint = worldAnchor + R(localPoint - localAnchor)}</li>
 *   <li>{@code localPoint = localAnchor + R^-1(worldPoint - worldAnchor)}</li>
 * </ul>
 *
 * <p>Kept strictly free of Minecraft/JOML imports so ship-frame math, range checks, and direction
 * projections are directly testable under fast headless JUnit.
 */
public final class SpaceTransform {

    private static final double EPSILON = 1e-12;

    public static final SpaceTransform IDENTITY = new SpaceTransform(
            Vec3d.ZERO, Vec3d.ZERO, 0.0, 0.0, 0.0, 1.0, true
    );

    private final Vec3d localAnchor;
    private final Vec3d worldAnchor;
    private final double qx;
    private final double qy;
    private final double qz;
    private final double qw;
    private final boolean identity;

    private SpaceTransform(
            Vec3d localAnchor,
            Vec3d worldAnchor,
            double qx,
            double qy,
            double qz,
            double qw,
            boolean identity
    ) {
        this.localAnchor = localAnchor;
        this.worldAnchor = worldAnchor;
        this.qx = qx;
        this.qy = qy;
        this.qz = qz;
        this.qw = qw;
        this.identity = identity;
    }

    /**
     * Builds a sanitized rigid transform from paired local/world anchor points and a rotation
     * quaternion {@code (qx, qy, qz, qw)}. Non-finite or zero-length quaternions fall back safely
     * to the identity rotation.
     */
    public static SpaceTransform of(
            Vec3d localAnchor,
            Vec3d worldAnchor,
            double qx,
            double qy,
            double qz,
            double qw
    ) {
        Vec3d loc = sanitizeVec(localAnchor);
        Vec3d wld = sanitizeVec(worldAnchor);

        double nx = 0.0;
        double ny = 0.0;
        double nz = 0.0;
        double nw = 1.0;
        if (Double.isFinite(qx) && Double.isFinite(qy) && Double.isFinite(qz) && Double.isFinite(qw)) {
            double lenSq = qx * qx + qy * qy + qz * qz + qw * qw;
            if (lenSq >= EPSILON) {
                double invLen = 1.0 / Math.sqrt(lenSq);
                nx = qx * invLen;
                ny = qy * invLen;
                nz = qz * invLen;
                nw = qw * invLen;
                if (nw < 0.0) {
                    nx = -nx;
                    ny = -ny;
                    nz = -nz;
                    nw = -nw;
                }
            }
        }

        boolean noRotation = Math.abs(nx) < 1e-9 && Math.abs(ny) < 1e-9 && Math.abs(nz) < 1e-9;
        boolean noTranslation = loc.equals(wld);
        if (noRotation && noTranslation) {
            return IDENTITY;
        }
        return new SpaceTransform(loc, wld, nx, ny, nz, nw, false);
    }

    public static SpaceTransform translation(Vec3d offset) {
        return of(Vec3d.ZERO, offset, 0.0, 0.0, 0.0, 1.0);
    }

    public boolean isIdentity() {
        return identity;
    }

    public Vec3d localAnchor() {
        return localAnchor;
    }

    public Vec3d worldAnchor() {
        return worldAnchor;
    }

    public double qx() {
        return qx;
    }

    public double qy() {
        return qy;
    }

    public double qz() {
        return qz;
    }

    public double qw() {
        return qw;
    }

    /**
     * Transforms a point from this frame's local space into host world space.
     */
    public Vec3d localPointToWorld(Vec3d localPoint) {
        Vec3d p = sanitizeVec(localPoint);
        if (identity) {
            return p;
        }
        Vec3d rel = p.subtract(localAnchor);
        Vec3d rotated = rotateByUnitQuat(qx, qy, qz, qw, rel);
        return worldAnchor.add(rotated);
    }

    /**
     * Transforms a point from host world space into this frame's local space.
     */
    public Vec3d worldPointToLocal(Vec3d worldPoint) {
        Vec3d p = sanitizeVec(worldPoint);
        if (identity) {
            return p;
        }
        Vec3d rel = p.subtract(worldAnchor);
        Vec3d rotated = rotateByUnitQuat(-qx, -qy, -qz, qw, rel);
        return localAnchor.add(rotated);
    }

    /**
     * Rotates a direction or velocity vector from local space into host world space (no translation).
     */
    public Vec3d localDirectionToWorld(Vec3d localDirection) {
        Vec3d d = sanitizeVec(localDirection);
        if (identity) {
            return d;
        }
        return rotateByUnitQuat(qx, qy, qz, qw, d);
    }

    /**
     * Rotates a direction or velocity vector from host world space into local space (no translation).
     */
    public Vec3d worldDirectionToLocal(Vec3d worldDirection) {
        Vec3d d = sanitizeVec(worldDirection);
        if (identity) {
            return d;
        }
        return rotateByUnitQuat(-qx, -qy, -qz, qw, d);
    }

    /**
     * Extracts intrinsic Y-X-Z Euler angles (pitch, yaw, roll, compass heading) for this frame.
     */
    public OrientationMath.EulerAngles orientation() {
        return identity ? OrientationMath.EulerAngles.ZERO : OrientationMath.fromQuaternion(qx, qy, qz, qw);
    }

    /**
     * Projects a point from {@code fromFrame} into {@code toFrame} via host world space.
     */
    public static Vec3d projectBetween(SpaceTransform fromFrame, SpaceTransform toFrame, Vec3d pointInFromFrame) {
        SpaceTransform from = fromFrame == null ? IDENTITY : fromFrame;
        SpaceTransform to = toFrame == null ? IDENTITY : toFrame;
        Vec3d world = from.localPointToWorld(pointInFromFrame);
        return to.worldPointToLocal(world);
    }

    /**
     * Rotates a direction vector from {@code fromFrame} into {@code toFrame} via host world space.
     */
    public static Vec3d projectDirectionBetween(SpaceTransform fromFrame, SpaceTransform toFrame, Vec3d dirInFromFrame) {
        SpaceTransform from = fromFrame == null ? IDENTITY : fromFrame;
        SpaceTransform to = toFrame == null ? IDENTITY : toFrame;
        Vec3d worldDir = from.localDirectionToWorld(dirInFromFrame);
        return to.worldDirectionToLocal(worldDir);
    }

    /**
     * Computes squared world-space distance between two points, each specified in its own frame.
     */
    public static double worldDistanceSquared(
            SpaceTransform frameA, Vec3d localPointA,
            SpaceTransform frameB, Vec3d localPointB
    ) {
        Vec3d wa = (frameA == null ? IDENTITY : frameA).localPointToWorld(localPointA);
        Vec3d wb = (frameB == null ? IDENTITY : frameB).localPointToWorld(localPointB);
        double dx = wa.x() - wb.x();
        double dy = wa.y() - wb.y();
        double dz = wa.z() - wb.z();
        return dx * dx + dy * dy + dz * dz;
    }

    public static boolean isWithinWorldRange(
            SpaceTransform frameA, Vec3d localPointA,
            SpaceTransform frameB, Vec3d localPointB,
            double maxRange
    ) {
        if (!Double.isFinite(maxRange) || maxRange < 0.0) {
            return false;
        }
        return worldDistanceSquared(frameA, localPointA, frameB, localPointB) <= maxRange * maxRange;
    }

    /**
     * Rotates {@code v} by unit quaternion {@code (x, y, z, w)} via {@code v + w*t + cross(q.xyz, t)},
     * where {@code t = 2 * cross(q.xyz, v)}.
     */
    private static Vec3d rotateByUnitQuat(double x, double y, double z, double w, Vec3d v) {
        double vx = v.x();
        double vy = v.y();
        double vz = v.z();

        double tx = 2.0 * (y * vz - z * vy);
        double ty = 2.0 * (z * vx - x * vz);
        double tz = 2.0 * (x * vy - y * vx);

        double rx = vx + w * tx + (y * tz - z * ty);
        double ry = vy + w * ty + (z * tx - x * tz);
        double rz = vz + w * tz + (x * ty - y * tx);
        return new Vec3d(WireValue.sanitize(rx), WireValue.sanitize(ry), WireValue.sanitize(rz));
    }

    private static Vec3d sanitizeVec(Vec3d v) {
        if (v == null) {
            return Vec3d.ZERO;
        }
        return new Vec3d(WireValue.sanitize(v.x()), WireValue.sanitize(v.y()), WireValue.sanitize(v.z()));
    }
}
