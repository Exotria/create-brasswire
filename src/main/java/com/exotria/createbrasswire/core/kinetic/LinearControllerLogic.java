package com.exotria.createbrasswire.core.kinetic;

/**
 * Pure-Java linear extension integration, proportional approach, and zero-overshoot target
 * snapping for the {@code Wired Linear Controller} driving Create Mechanical Pistons, Gantries,
 * and Rope / Elevator Pulleys.
 *
 * <p>Uses Create's verified {@code KineticBlockEntity.convertToLinear(rpm) = rpm / 512.0}
 * conversion factor (clamped to {@code ±0.49} blocks/tick per Create's {@code LinearActuatorBlockEntity}).
 */
public final class LinearControllerLogic {

    /** Exact Create linear travel per tick per RPM ({@code 1.0 / 512.0} blocks/tick/RPM). */
    public static final double BLOCKS_PER_RPM_TICK = 1.0 / 512.0;

    /** Maximum linear travel per tick enforced by Create's {@code LinearActuatorBlockEntity}. */
    public static final double MAX_BLOCKS_PER_TICK = 0.49;

    public static final double DEADBAND_BLOCKS = 0.02;
    public static final double DEFAULT_MAX_RPM = 64.0;
    public static final double MIN_MAX_RPM = 1.0;
    public static final double MAX_EXTENSION_LIMIT = 256.0;

    public record LinearStepResult(
            double nextExtension,
            double commandRpm,
            boolean atTarget,
            boolean moving
    ) {}

    private LinearControllerLogic() {}

    public static double sanitizeExtension(double raw) {
        if (!Double.isFinite(raw)) {
            return 0.0;
        }
        return Math.max(-MAX_EXTENSION_LIMIT, Math.min(MAX_EXTENSION_LIMIT, raw));
    }

    public static double sanitizeMaxRpm(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_MAX_RPM;
        }
        return Math.max(MIN_MAX_RPM, Math.min(SpeedRegulatorLogic.MAX_RPM, raw));
    }

    /** Converts signed shaft RPM into Create linear travel (blocks/tick), clamped to {@code ±0.49}. */
    public static double rpmToBlocksPerTick(double rpm) {
        if (!Double.isFinite(rpm)) {
            return 0.0;
        }
        double raw = rpm * BLOCKS_PER_RPM_TICK;
        return Math.max(-MAX_BLOCKS_PER_TICK, Math.min(MAX_BLOCKS_PER_TICK, raw));
    }

    /**
     * Computes one tick of linear actuation and the signed command RPM required on the output shaft.
     *
     * @param currentExtension   integrated extension (or directly measured {@code LinearActuatorBlockEntity.offset})
     * @param targetExtension    desired extension in blocks
     * @param maxRpm             speed limit in RPM
     * @param enabled            true when {@code Enable} is high
     * @param hasKineticPower    true when upstream kinetic source is spinning and not overstressed
     * @param invertDirection    when true, negates shaft RPM sign (e.g. inverted pulley/piston facing)
     * @param useDirectFeedback  when true, skips dead-reckoning integration because {@code currentExtension}
     *                           was read directly from a coupled {@code LinearActuatorBlockEntity}
     * @param actualOutputRpm    current live output shaft RPM from the previous tick
     */
    public static LinearStepResult computeStep(
            double currentExtension,
            double targetExtension,
            double maxRpm,
            boolean enabled,
            boolean hasKineticPower,
            boolean invertDirection,
            boolean useDirectFeedback,
            double actualOutputRpm
    ) {
        double safeCurr = sanitizeExtension(currentExtension);
        double safeTarget = sanitizeExtension(targetExtension);
        double safeMaxRpm = sanitizeMaxRpm(maxRpm);
        double dirSign = invertDirection ? -1.0 : 1.0;

        double nextExt = safeCurr;
        double stepDelta = 0.0;
        if (!useDirectFeedback && hasKineticPower && Double.isFinite(actualOutputRpm)) {
            stepDelta = rpmToBlocksPerTick(actualOutputRpm * dirSign);
            nextExt = sanitizeExtension(safeCurr + stepDelta);
        }

        if (!enabled) {
            boolean at = Math.abs(safeTarget - nextExt) <= DEADBAND_BLOCKS;
            return new LinearStepResult(nextExt, 0.0, at, false);
        }

        double prevError = safeTarget - safeCurr;
        double error = safeTarget - nextExt;
        boolean crossedTarget = !useDirectFeedback
                && prevError * error < 0.0
                && Math.abs(prevError) <= Math.abs(stepDelta) + DEADBAND_BLOCKS;

        if (Math.abs(error) <= DEADBAND_BLOCKS || crossedTarget) {
            double snapped = useDirectFeedback ? nextExt : safeTarget;
            return new LinearStepResult(snapped, 0.0, true, false);
        }

        double idealRpm = Math.abs(error) / BLOCKS_PER_RPM_TICK;
        double mag = Math.min(safeMaxRpm, Math.max(MIN_MAX_RPM, Math.rint(idealRpm)));
        double signedRpm = (error > 0.0 ? mag : -mag) * dirSign;
        return new LinearStepResult(nextExt, signedRpm, false, hasKineticPower);
    }
}
