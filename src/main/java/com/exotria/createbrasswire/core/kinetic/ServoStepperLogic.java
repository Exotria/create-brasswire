package com.exotria.createbrasswire.core.kinetic;

/**
 * Pure-Java angular integration, proportional approach, deadband snapping, and torque-limit
 * clutch math shared by the Wired Stepper and Tier 3 Precision Servo.
 */
public final class ServoStepperLogic {

    /** Exact Create shaft rotation per tick per RPM ({@code 360 / 1200}). */
    public static final double DEGREES_PER_RPM_TICK = 0.3;

    public static final double STEPPER_DEADBAND_DEG = 0.5;
    public static final double SERVO_DEADBAND_DEG = 0.1;

    public static final double DEFAULT_STEPPER_MAX_RPM = 32.0;
    public static final double DEFAULT_SERVO_MAX_RPM = 64.0;
    public static final double MIN_MAX_RPM = 1.0;

    public static final double MAX_ANGLE_LIMIT = 1_000_000.0;
    public static final double MAX_SU_LIMIT = 1_000_000.0;
    public static final int CLUTCH_REENGAGE_TICKS = 10;

    public record AngleStepResult(
            double nextAngleDeg,
            double commandRpm,
            boolean atTarget,
            boolean moving,
            boolean slipping
    ) {}

    private ServoStepperLogic() {}

    public static double sanitizeAngle(double raw) {
        if (!Double.isFinite(raw)) {
            return 0.0;
        }
        return Math.max(-MAX_ANGLE_LIMIT, Math.min(MAX_ANGLE_LIMIT, raw));
    }

    public static double sanitizeMaxRpm(double raw, double fallback) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return fallback;
        }
        return Math.max(MIN_MAX_RPM, Math.min(SpeedRegulatorLogic.MAX_RPM, raw));
    }

    /** Returns {@code 0.0} (unlimited) when non-finite or non-positive. */
    public static double sanitizeMaxSu(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(MAX_SU_LIMIT, raw));
    }

    /** Returns true when a torque-limited clutch should slip based on network stress vs {@code maxSu}. */
    public static boolean shouldClutchSlip(double maxSu, float currentNetworkStress, boolean overStressed) {
        if (maxSu <= 0.0) {
            return overStressed;
        }
        return overStressed || (Float.isFinite(currentNetworkStress) && currentNetworkStress > maxSu);
    }

    /**
     * Integrates one tick of shaft rotation and computes the next proportional approach RPM with
     * zero-overshoot target snapping.
     */
    public static AngleStepResult computeStep(
            double currentAngle,
            double targetAngle,
            double maxRpm,
            double deadbandDeg,
            boolean enabled,
            boolean hasKineticPower,
            boolean clutchSlipping,
            double actualOutputRpm
    ) {
        double safeCurr = sanitizeAngle(currentAngle);
        double safeTarget = sanitizeAngle(targetAngle);
        double safeMaxRpm = sanitizeMaxRpm(maxRpm, DEFAULT_STEPPER_MAX_RPM);
        double safeDeadband = Math.max(0.01, Math.abs(deadbandDeg));

        double stepDelta = (hasKineticPower && !clutchSlipping && Double.isFinite(actualOutputRpm))
                ? actualOutputRpm * DEGREES_PER_RPM_TICK
                : 0.0;
        double integrated = sanitizeAngle(safeCurr + stepDelta);

        if (!enabled) {
            boolean at = Math.abs(safeTarget - integrated) <= safeDeadband;
            return new AngleStepResult(integrated, 0.0, at, false, false);
        }
        if (clutchSlipping) {
            boolean at = Math.abs(safeTarget - integrated) <= safeDeadband;
            return new AngleStepResult(integrated, 0.0, at, false, true);
        }

        double prevError = safeTarget - safeCurr;
        double error = safeTarget - integrated;
        boolean crossedTarget = prevError * error < 0.0
                && Math.abs(prevError) <= Math.abs(stepDelta) + safeDeadband;

        if (Math.abs(error) <= safeDeadband || crossedTarget) {
            return new AngleStepResult(safeTarget, 0.0, true, false, false);
        }

        double idealRpm = Math.abs(error) / DEGREES_PER_RPM_TICK;
        double mag = Math.min(safeMaxRpm, Math.max(MIN_MAX_RPM, Math.rint(idealRpm)));
        double signedRpm = error > 0.0 ? mag : -mag;
        return new AngleStepResult(integrated, signedRpm, false, hasKineticPower, false);
    }
}
