package com.exotria.createbrasswire.core.resonance;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.List;

/**
 * Pure-Java acoustic containment and seismic motion radar math for Priority 5B
 * {@code Two-Stage Warden Acoustic Containment} ({@code sculk_stasis_jar}) and the compact
 * {@code 1×1 Warden Heart Jar} ({@code warden_heart_jar}).
 */
public final class WardenContainmentLogic {

    public static final double PACIFY_FREQ_HZ = 12.0; // Infrasound trance frequency
    public static final double PACIFY_MIN_AMP = 0.45;
    public static final double TRANCE_HOLD_SEC = 4.0;
    public static final double DEFAULT_RADAR_RADIUS = 16.0;
    public static final double MIN_RADAR_RADIUS = 4.0;
    public static final double MAX_RADAR_RADIUS = 24.0;
    public static final long SONIC_PULSE_COOLDOWN_TICKS = 60L;

    private WardenContainmentLogic() {}

    public record TranceStep(boolean pacified, double nextProgress, boolean readyToCollapse) {}

    public record EntityMotionSample(Vec3d pos, double speedBlocksPerTick, double distance) {}

    public record RadarSummary(
            double vibrationLevel,
            int movingCount,
            Vec3d nearestPos,
            double nearestDistance,
            int heartbeatPeriodTicks
    ) {
        public static final RadarSummary QUIET = new RadarSummary(0.0, 0, Vec3d.ZERO, 0.0, 40);
    }

    public static double clampRadarRadius(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_RADAR_RADIUS;
        }
        return Math.max(MIN_RADAR_RADIUS, Math.min(MAX_RADAR_RADIUS, raw));
    }

    /** Steps Stage 1/2 infrasonic Warden trance &amp; collapse readiness. */
    public static TranceStep stepTrance(
            boolean wardenNearby,
            boolean jarPrimed,
            double infrasonicAmpAt12Hz,
            double currentProgress,
            double dtSec
    ) {
        double dt = Double.isFinite(dtSec) && dtSec > 0.0 ? Math.min(dtSec, 2.0) : 0.0;
        double prog = Double.isFinite(currentProgress) ? Math.max(0.0, Math.min(1.0, currentProgress)) : 0.0;
        boolean pacified = wardenNearby && Double.isFinite(infrasonicAmpAt12Hz) && infrasonicAmpAt12Hz >= PACIFY_MIN_AMP;

        if (pacified && jarPrimed) {
            prog = Math.min(1.0, prog + (dt / TRANCE_HOLD_SEC));
        } else {
            prog = Math.max(0.0, prog - (dt * 0.4));
        }
        return new TranceStep(pacified, prog, pacified && jarPrimed && prog >= 1.0 - 1e-6);
    }

    /** Computes through-wall seismic {@code VibrationLevel (0..1)} and accelerating heartbeat cadence. */
    public static RadarSummary summarizeSeismicMotion(List<EntityMotionSample> samples, double radius) {
        if (samples == null || samples.isEmpty()) {
            return RadarSummary.QUIET;
        }
        double safeRadius = clampRadarRadius(radius);
        double totalEnergy = 0.0;
        int moving = 0;
        Vec3d nearestPos = Vec3d.ZERO;
        double bestDist = Double.POSITIVE_INFINITY;

        for (EntityMotionSample s : samples) {
            if (s == null || s.distance() > safeRadius) continue;
            double speed = Math.max(0.0, s.speedBlocksPerTick());
            if (speed < 0.015) {
                continue; // sneaking/stationary entities emit minimal vibration
            }
            moving++;
            double prox = Math.max(0.1, 1.0 - (s.distance() / safeRadius));
            totalEnergy += Math.min(1.0, speed * 4.5) * prox;
            if (s.distance() < bestDist) {
                bestDist = s.distance();
                nearestPos = s.pos();
            }
        }
        if (moving == 0) {
            return RadarSummary.QUIET;
        }
        double vib = Math.max(0.0, Math.min(1.0, totalEnergy));
        // Heartbeat accelerates from 40 ticks (calm) down to 10 ticks (intense proximity)
        int period = Math.max(10, (int) Math.round(40.0 - vib * 30.0));
        return new RadarSummary(vib, moving, nearestPos, bestDist, period);
    }
}
