package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java astronomical, clock, accelerometer, and hydro-sensor math shared by Priority 4's
 * compact 3x3 sensor modules ({@code Brass Chronometer}, {@code Weather / Hydro Sensor},
 * {@code Accelerometer}, and {@code Target Inspector}).
 */
public final class CompactSensorMath {

    public static final long TICKS_PER_DAY = 24_000L;
    public static final double GRAVITY_MPS2 = 9.81;
    public static final double DEFAULT_IMPACT_G = 2.5;
    public static final int MAX_WATER_DEPTH_SCAN = 64;

    public record ClockReading(
            int timeOfDay,
            int hour24,
            int minute,
            long dayCount,
            boolean alarmActive
    ) {}

    public record SunReading(
            double elevationDeg,
            Vec3d sunUnitVec
    ) {}

    public record AccelReading(
            Vec3d accelMps2,
            double gForce,
            boolean impactTriggered
    ) {}

    private CompactSensorMath() {}

    /**
     * Converts Minecraft {@code dayTime} (where {@code 0} = 06:00 sunrise, {@code 6000} = 12:00 noon,
     * {@code 18000} = 00:00 midnight) into 24-hour clock components and evaluates the alarm window.
     */
    public static ClockReading computeClock(long dayTime, double alarmTimeTicks, double alarmWindowTicks) {
        long safeDayTime = Math.max(0L, dayTime);
        int tod = (int) (safeDayTime % TICKS_PER_DAY);
        long dayCount = safeDayTime / TICKS_PER_DAY;

        // 0 ticks = 06:00; 1000 ticks = 1 hour
        int shiftedTicks = (tod + 6000) % 24000;
        int hour24 = shiftedTicks / 1000;
        int minute = (int) Math.floor(((shiftedTicks % 1000) / 1000.0) * 60.0);
        minute = Math.max(0, Math.min(59, minute));

        boolean alarm = false;
        if (Double.isFinite(alarmTimeTicks) && alarmTimeTicks >= 0.0) {
            int target = ((int) Math.floor(alarmTimeTicks)) % 24000;
            int window = (Double.isFinite(alarmWindowTicks) && alarmWindowTicks > 0.0)
                    ? Math.max(1, Math.min(12000, (int) Math.round(alarmWindowTicks)))
                    : 200;
            int delta = Math.floorMod(tod - target, 24000);
            alarm = delta < window;
        }
        return new ClockReading(tod, hour24, minute, dayCount, alarm);
    }

    /**
     * Computes sun elevation ({@code -90..+90} deg) and unit direction vector {@code SunVec}
     * (rising in East {@code +X} at {@code timeOfDay=0}, overhead {@code +Y} at {@code 6000},
     * setting in West {@code -X} at {@code 12000}).
     */
    public static SunReading computeSun(int timeOfDay) {
        int tod = Math.floorMod(timeOfDay, 24000);
        double angleRad = (tod / 24000.0) * Math.PI * 2.0;
        double sx = Math.cos(angleRad); // +1 East at sunrise (0), -1 West at sunset (12000)
        double sy = Math.sin(angleRad); // +1 Zenith at noon (6000), -1 Nadir at midnight (18000)
        double elevDeg = Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, sy))));
        return new SunReading(cleanZero(elevDeg), new Vec3d(cleanZero(sx), cleanZero(sy), 0.0));
    }

    /**
     * Computes linear acceleration ({@code m/s²}), scalar {@code GForce}, and impact detection from
     * two velocity samples (in blocks/sec = {@code m/s}) separated by {@code dtSeconds}.
     */
    public static AccelReading computeAcceleration(
            Vec3d prevVelMps,
            Vec3d currVelMps,
            double dtSeconds,
            double impactThresholdG
    ) {
        if (prevVelMps == null || currVelMps == null || !Double.isFinite(dtSeconds) || dtSeconds <= 1e-4) {
            return new AccelReading(Vec3d.ZERO, 0.0, false);
        }
        double ax = (currVelMps.x() - prevVelMps.x()) / dtSeconds;
        double ay = (currVelMps.y() - prevVelMps.y()) / dtSeconds;
        double az = (currVelMps.z() - prevVelMps.z()) / dtSeconds;
        if (!Double.isFinite(ax) || !Double.isFinite(ay) || !Double.isFinite(az)) {
            return new AccelReading(Vec3d.ZERO, 0.0, false);
        }
        double mag = Math.sqrt(ax * ax + ay * ay + az * az);
        double g = mag / GRAVITY_MPS2;
        double thresh = (Double.isFinite(impactThresholdG) && impactThresholdG > 0.05)
                ? impactThresholdG
                : DEFAULT_IMPACT_G;
        return new AccelReading(
                new Vec3d(cleanZero(ax), cleanZero(ay), cleanZero(az)),
                cleanZero(g),
                g >= thresh
        );
    }

    private static double cleanZero(double v) {
        return Math.abs(v) < 1e-9 ? 0.0 : v;
    }
}
