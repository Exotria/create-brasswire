package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.List;

/**
 * Pure-Java math for {@code Sublevel / Contraption Proximity Sensor} ({@code chip:sublevel_proximity})
 * and {@code 3x3 Compact Ultrasonic Rangefinder} ({@code chip:ultrasonic_rangefinder}).
 */
public final class ProximityAndRangeMath {

    public static final double PROX_MIN_RADIUS = 2.0;
    public static final double PROX_MAX_RADIUS = 48.0;
    public static final double PROX_DEFAULT_RADIUS = 16.0;

    public static final double ULTRA_MIN_RANGE = 1.0;
    public static final double ULTRA_MAX_RANGE = 16.0;
    public static final double ULTRA_DEFAULT_RANGE = 16.0;

    public record ProximityCandidate(TargetRef target, Vec3d worldPos) {}

    public record ProximityResult(
            boolean detected,
            int count,
            TargetRef closestTarget,
            double distance,
            Vec3d closestWorldPos,
            Vec3d relativeDelta
    ) {
        public static final ProximityResult NONE = new ProximityResult(
                false, 0, TargetRef.EMPTY, 0.0, Vec3d.ZERO, Vec3d.ZERO);
    }

    private ProximityAndRangeMath() {}

    public static double clampProximityRadius(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return PROX_DEFAULT_RADIUS;
        }
        return Math.max(PROX_MIN_RADIUS, Math.min(PROX_MAX_RADIUS, raw));
    }

    public static double clampUltrasonicRange(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return ULTRA_DEFAULT_RANGE;
        }
        return Math.max(ULTRA_MIN_RANGE, Math.min(ULTRA_MAX_RANGE, raw));
    }

    /** Picks the closest candidate within {@code radiusBlocks} of {@code sensorWorldPos}. */
    public static ProximityResult selectClosest(
            Vec3d sensorWorldPos,
            double radiusBlocks,
            List<ProximityCandidate> candidates
    ) {
        if (sensorWorldPos == null || candidates == null || candidates.isEmpty()) {
            return ProximityResult.NONE;
        }
        double rad = clampProximityRadius(radiusBlocks);
        double radSq = rad * rad;

        int count = 0;
        double bestDistSq = Double.POSITIVE_INFINITY;
        TargetRef bestTarget = TargetRef.EMPTY;
        Vec3d bestWorldPos = Vec3d.ZERO;

        for (ProximityCandidate c : candidates) {
            if (c == null || c.worldPos() == null) {
                continue;
            }
            double dx = c.worldPos().x() - sensorWorldPos.x();
            double dy = c.worldPos().y() - sensorWorldPos.y();
            double dz = c.worldPos().z() - sensorWorldPos.z();
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq <= radSq) {
                count++;
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    bestTarget = c.target() == null ? TargetRef.EMPTY : c.target();
                    bestWorldPos = c.worldPos();
                }
            }
        }

        if (count == 0) {
            return ProximityResult.NONE;
        }
        Vec3d rel = new Vec3d(
                bestWorldPos.x() - sensorWorldPos.x(),
                bestWorldPos.y() - sensorWorldPos.y(),
                bestWorldPos.z() - sensorWorldPos.z()
        );
        return new ProximityResult(true, count, bestTarget, Math.sqrt(bestDistSq), bestWorldPos, rel);
    }
}
