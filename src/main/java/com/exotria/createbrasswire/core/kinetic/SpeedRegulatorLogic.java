package com.exotria.createbrasswire.core.kinetic;

/**
 * Pure-Java quantization, throttle-bypass, speed ratio, and stress math for the
 * Wired Speed Regulator (and shared kinetic actuators).
 */
public final class SpeedRegulatorLogic {

    public static final double MAX_RPM = 256.0;
    public static final double MIN_RPM = -256.0;
    public static final double QUANTIZE_STEP_RPM = 1.0;
    public static final int UPDATE_COOLDOWN_TICKS = 4;

    public static final double RPM_EPSILON = 1e-3;
    public static final double MODIFIER_EPSILON = 1e-4;

    private SpeedRegulatorLogic() {}

    /** Clamps, quantizes to {@link #QUANTIZE_STEP_RPM}, and zeroes when disabled or non-finite. */
    public static double sanitizeTargetRpm(double raw, boolean enabled) {
        if (!enabled || !Double.isFinite(raw)) {
            return 0.0;
        }
        double clamped = Math.max(MIN_RPM, Math.min(MAX_RPM, raw));
        double quantized = Math.rint(clamped / QUANTIZE_STEP_RPM) * QUANTIZE_STEP_RPM;
        if (Math.abs(quantized) < RPM_EPSILON) {
            return 0.0;
        }
        return quantized;
    }

    /**
     * Returns true when a speed transition must bypass the 5 Hz cooldown throttle immediately:
     * stop, start from zero, or direction reversal.
     */
    public static boolean shouldBypassThrottle(double currentAppliedRpm, double desiredQuantizedRpm) {
        boolean currZero = Math.abs(currentAppliedRpm) <= RPM_EPSILON;
        boolean nextZero = Math.abs(desiredQuantizedRpm) <= RPM_EPSILON;
        if (!currZero && nextZero) {
            return true;
        }
        if (currZero && !nextZero) {
            return true;
        }
        return (currentAppliedRpm > RPM_EPSILON && desiredQuantizedRpm < -RPM_EPSILON)
                || (currentAppliedRpm < -RPM_EPSILON && desiredQuantizedRpm > RPM_EPSILON);
    }

    /** Returns true if a kinetic network re-propagation should be committed on {@code currentTick}. */
    public static boolean shouldCommitUpdate(
            double currentAppliedRpm,
            double desiredQuantizedRpm,
            long lastCommitTick,
            long currentTick
    ) {
        if (Math.abs(currentAppliedRpm - desiredQuantizedRpm) < RPM_EPSILON) {
            return false;
        }
        if (shouldBypassThrottle(currentAppliedRpm, desiredQuantizedRpm)) {
            return true;
        }
        return lastCommitTick < 0L
                || currentTick < lastCommitTick
                || (currentTick - lastCommitTick) >= UPDATE_COOLDOWN_TICKS;
    }

    /** Computes Create's split-shaft rotation speed modifier from input speed to desired output RPM. */
    public static float computeRotationModifier(float inputTheoreticalSpeed, double appliedTargetRpm) {
        if (!Float.isFinite(inputTheoreticalSpeed)
                || Math.abs(inputTheoreticalSpeed) < MODIFIER_EPSILON
                || Math.abs(appliedTargetRpm) < RPM_EPSILON) {
            return 0.0f;
        }
        double ratio = appliedTargetRpm / inputTheoreticalSpeed;
        double clamped = Math.max(MIN_RPM, Math.min(MAX_RPM, ratio));
        return Math.abs(clamped) < MODIFIER_EPSILON ? 0.0f : (float) clamped;
    }

    /** Computes reported output RPM accounting for overstress and disabled/zero states. */
    public static double computeActualOutputRpm(float currentSpeed, boolean overStressed, float outputModifier) {
        if (overStressed
                || !Float.isFinite(currentSpeed)
                || Math.abs(currentSpeed) < MODIFIER_EPSILON
                || Math.abs(outputModifier) < MODIFIER_EPSILON) {
            return 0.0;
        }
        double out = (double) currentSpeed * outputModifier;
        return Math.abs(out) < RPM_EPSILON ? 0.0 : out;
    }

    /** Computes network stress/capacity ratio safely without NaN/Infinity. */
    public static double computeStressRatio(float stress, float capacity) {
        if (!Float.isFinite(stress) || !Float.isFinite(capacity)) {
            return 0.0;
        }
        if (capacity <= 0.0f) {
            return stress > 0.0f ? 1.0 : 0.0;
        }
        return Math.max(0.0, (double) stress / capacity);
    }
}
