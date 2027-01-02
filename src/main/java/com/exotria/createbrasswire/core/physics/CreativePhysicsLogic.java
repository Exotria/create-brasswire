package com.exotria.createbrasswire.core.physics;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java server clamps and control math for Creative / Admin-only physics, portal, and
 * chunkloader blocks &amp; 3x3 micro-chips ({@code ApplyForce}, {@code ApplyAngForce},
 * {@code Keep Upright}, {@code Hoverball}, {@code WirePortal}, {@code WireChunkloader}).
 */
public final class CreativePhysicsLogic {

    public static final double DEFAULT_MAX_FORCE = 120.0;
    public static final double DEFAULT_MAX_TORQUE = 90.0;
    public static final double DEFAULT_PORTAL_MAX_DIST = 512.0;
    public static final int DEFAULT_MAX_CHUNKLOADER_RADIUS = 1; // 3x3 chunks

    private CreativePhysicsLogic() {}

    /** Sanitizes non-finite components and clamps magnitude to {@code <= maxMag}. */
    public static Vec3d clampVector(Vec3d raw, double maxMag) {
        if (raw == null) {
            return Vec3d.ZERO;
        }
        double limit = Math.max(0.0, Double.isFinite(maxMag) ? maxMag : 0.0);
        double x = Double.isFinite(raw.x()) ? raw.x() : 0.0;
        double y = Double.isFinite(raw.y()) ? raw.y() : 0.0;
        double z = Double.isFinite(raw.z()) ? raw.z() : 0.0;
        double lenSq = x * x + y * y + z * z;
        if (lenSq <= 1e-12 || limit <= 1e-9) {
            return Vec3d.ZERO;
        }
        if (lenSq <= limit * limit) {
            return new Vec3d(x, y, z);
        }
        double scale = limit / Math.sqrt(lenSq);
        return new Vec3d(x * scale, y * scale, z * scale);
    }

    /**
     * Computes instant Creative {@code Keep Upright} restoring torque vector {@code (PitchTorque, 0, RollTorque)}
     * driving pitch and roll angles smoothly to {@code 0°}.
     */
    public static Vec3d computeKeepUprightTorque(
            double pitchDeg,
            double rollDeg,
            double strength,
            double maxTorque
    ) {
        double s = Math.max(0.0, Math.min(1.0, Double.isFinite(strength) ? strength : 0.0));
        if (s <= 1e-6) {
            return Vec3d.ZERO;
        }
        double p = Double.isFinite(pitchDeg) ? pitchDeg : 0.0;
        double r = Double.isFinite(rollDeg) ? rollDeg : 0.0;
        // Proportional restoring torque normalized at 45 degrees -> full maxTorque * strength
        double tx = (-p / 45.0) * maxTorque * s;
        double tz = (-r / 45.0) * maxTorque * s;
        return clampVector(new Vec3d(tx, 0.0, tz), maxTorque);
    }

    /**
     * Computes bounded vertical hover force for the Creative {@code Hoverball} altitude controller.
     */
    public static double computeHoverForceY(
            double currentY,
            double targetY,
            double velocityY,
            double stiffness,
            double damping,
            double maxForce
    ) {
        if (!Double.isFinite(currentY) || !Double.isFinite(targetY)) {
            return 0.0;
        }
        double k = Math.max(0.05, Math.min(20.0, Double.isFinite(stiffness) ? stiffness : 1.5));
        double c = Math.max(0.0, Math.min(20.0, Double.isFinite(damping) ? damping : 0.8));
        double vy = Double.isFinite(velocityY) ? velocityY : 0.0;
        double raw = (targetY - currentY) * k - vy * c;
        double lim = Math.max(0.0, Double.isFinite(maxForce) ? maxForce : DEFAULT_MAX_FORCE);
        return Math.max(-lim, Math.min(lim, raw));
    }

    public record PortalCheck(boolean allowed, String faultReason, double distance) {}

    /** Validates a {@code WirePortal} destination against server clamps and finite bounds. */
    public static PortalCheck validatePortalDestination(
            Vec3d origin,
            Vec3d dest,
            boolean enabled,
            double maxDistance
    ) {
        if (!enabled) {
            return new PortalCheck(false, "PORTAL_DISABLED", 0.0);
        }
        if (origin == null || dest == null
                || !Double.isFinite(dest.x()) || !Double.isFinite(dest.y()) || !Double.isFinite(dest.z())) {
            return new PortalCheck(false, "INVALID_COORDS", 0.0);
        }
        if (dest.y() < -64.0 || dest.y() > 320.0) {
            return new PortalCheck(false, "OUT_OF_WORLD_Y", 0.0);
        }
        double dist = origin.distanceTo(dest);
        if (dist > Math.max(1.0, maxDistance)) {
            return new PortalCheck(false, "EXCEEDS_MAX_DISTANCE", dist);
        }
        return new PortalCheck(true, "", dist);
    }

    /** Clamps a chunkloader radius request into {@code [0, maxAllowedRadius]}. */
    public static int clampChunkloaderRadius(int requestedRadius, int maxAllowedRadius) {
        int cap = Math.max(0, Math.min(3, maxAllowedRadius));
        return Math.max(0, Math.min(cap, requestedRadius));
    }

    /** Total chunks forced for a square chunk radius {@code r}: {@code (2r + 1)^2}. */
    public static int chunkCountForRadius(int radius) {
        int side = 2 * Math.max(0, radius) + 1;
        return side * side;
    }
}
