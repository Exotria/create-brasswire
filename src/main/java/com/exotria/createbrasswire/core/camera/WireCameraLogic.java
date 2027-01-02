package com.exotria.createbrasswire.core.camera;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java math for Priority 5A {@code Camera Block} ({@code wire_camera}) &amp;
 * Full-Screen {@code Periscope Viewport} including {@code [Adv]} Spline Dolly &amp; {@code LookAt}
 * Cutscene Mode and solid-block LOS anti-X-ray clamping.
 */
public final class WireCameraLogic {

    public static final double DEFAULT_MAX_TETHER_RADIUS = 24.0;
    public static final double MAX_ALLOWED_TETHER_RADIUS = 32.0;
    public static final double DEFAULT_MAX_VIEW_RANGE = 128.0;
    public static final double MIN_ZOOM = 1.0;
    public static final double MAX_ZOOM = 8.0;
    public static final double LOS_BACKOFF_BLOCKS = 0.25;

    private WireCameraLogic() {}

    public record CameraPose(
            Vec3d pos,
            double yawDeg,
            double pitchDeg,
            double rollDeg,
            double zoom,
            boolean active,
            boolean dollyClamped
    ) {
        public Vec3d viewDirection() {
            double yawRad = Math.toRadians(yawDeg);
            double pitchRad = Math.toRadians(pitchDeg);
            double cosPitch = Math.cos(pitchRad);
            return new Vec3d(
                    -Math.sin(yawRad) * cosPitch,
                    -Math.sin(pitchRad),
                    Math.cos(yawRad) * cosPitch
            );
        }
    }

    public record YawPitch(double yawDeg, double pitchDeg) {}

    public static double clampZoom(double rawZoom) {
        if (!Double.isFinite(rawZoom) || rawZoom <= 0.0) {
            return MIN_ZOOM;
        }
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, rawZoom));
    }

    public static double clampPitch(double rawPitch) {
        if (!Double.isFinite(rawPitch)) {
            return 0.0;
        }
        return Math.max(-89.5, Math.min(89.5, rawPitch));
    }

    public static double clampRoll(double rawRoll) {
        if (!Double.isFinite(rawRoll)) {
            return 0.0;
        }
        return Math.max(-90.0, Math.min(90.0, rawRoll));
    }

    public static double wrapYaw(double rawYaw) {
        if (!Double.isFinite(rawYaw)) {
            return 0.0;
        }
        return ((rawYaw % 360.0) + 540.0) % 360.0 - 180.0;
    }

    /** Clamps a desired dolly offset vector to a sphere of radius {@code maxTetherRadius}. */
    public static Vec3d clampDollyOffset(Vec3d offset, double maxTetherRadius) {
        if (offset == null) {
            return Vec3d.ZERO;
        }
        double limit = Math.max(0.0, Math.min(MAX_ALLOWED_TETHER_RADIUS,
                Double.isFinite(maxTetherRadius) ? maxTetherRadius : DEFAULT_MAX_TETHER_RADIUS));
        double len = Math.sqrt(offset.x() * offset.x() + offset.y() * offset.y() + offset.z() * offset.z());
        if (!Double.isFinite(len) || len <= 1e-6 || limit <= 0.0) {
            return limit <= 0.0 ? Vec3d.ZERO : offset;
        }
        if (len <= limit) {
            return offset;
        }
        double scale = limit / len;
        return new Vec3d(offset.x() * scale, offset.y() * scale, offset.z() * scale);
    }

    /**
     * Pulls the camera lens {@value #LOS_BACKOFF_BLOCKS} blocks back from a solid raycast hit
     * toward {@code origin} so a Spline Dolly can never clip through walls for X-ray vision.
     */
    public static Vec3d applyLosBackoff(Vec3d origin, Vec3d hitPoint) {
        if (origin == null || hitPoint == null) {
            return origin == null ? Vec3d.ZERO : origin;
        }
        double dx = hitPoint.x() - origin.x();
        double dy = hitPoint.y() - origin.y();
        double dz = hitPoint.z() - origin.z();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist <= LOS_BACKOFF_BLOCKS) {
            return origin;
        }
        double keep = (dist - LOS_BACKOFF_BLOCKS) / dist;
        return new Vec3d(origin.x() + dx * keep, origin.y() + dy * keep, origin.z() + dz * keep);
    }

    /** Computes Minecraft-convention {@code (yaw, pitch)} in degrees looking from {@code camPos} to {@code targetPos}. */
    public static YawPitch computeLookAtAngles(Vec3d camPos, Vec3d targetPos) {
        if (camPos == null || targetPos == null) {
            return new YawPitch(0.0, 0.0);
        }
        double dx = targetPos.x() - camPos.x();
        double dy = targetPos.y() - camPos.y();
        double dz = targetPos.z() - camPos.z();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        if (horiz < 1e-6 && Math.abs(dy) < 1e-6) {
            return new YawPitch(0.0, 0.0);
        }
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        double pitch = clampPitch(Math.toDegrees(-Math.atan2(dy, horiz)));
        return new YawPitch(wrapYaw(yaw), pitch);
    }

    public static double computeZoomedFov(double baseFovDeg, double zoom) {
        double safeFov = Double.isFinite(baseFovDeg) && baseFovDeg > 10.0 ? baseFovDeg : 70.0;
        double safeZoom = clampZoom(zoom);
        return Math.max(10.0, safeFov / safeZoom);
    }

    public static CameraPose resolvePose(
            Vec3d clampedWorldPos,
            double baseYawDeg,
            double basePitchDeg,
            double yawOffsetDeg,
            double pitchOffsetDeg,
            double rollDeg,
            double zoom,
            boolean active,
            boolean dollyClamped,
            boolean hasLookAt,
            Vec3d lookAtWorldPos
    ) {
        double finalYaw;
        double finalPitch;
        if (hasLookAt && lookAtWorldPos != null) {
            YawPitch yp = computeLookAtAngles(clampedWorldPos, lookAtWorldPos);
            finalYaw = yp.yawDeg();
            finalPitch = yp.pitchDeg();
        } else {
            finalYaw = wrapYaw(baseYawDeg + (Double.isFinite(yawOffsetDeg) ? yawOffsetDeg : 0.0));
            finalPitch = clampPitch(basePitchDeg + (Double.isFinite(pitchOffsetDeg) ? pitchOffsetDeg : 0.0));
        }
        return new CameraPose(
                clampedWorldPos,
                finalYaw,
                finalPitch,
                clampRoll(rollDeg),
                clampZoom(zoom),
                active,
                dollyClamped
        );
    }
}
