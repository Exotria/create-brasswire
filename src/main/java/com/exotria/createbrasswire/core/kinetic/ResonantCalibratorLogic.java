package com.exotria.createbrasswire.core.kinetic;

import java.util.Locale;

/**
 * Pure-Java waveform &amp; clarity math for the Tier 3 {@code Resonant Calibrator} benchtop trainer.
 *
 * <p>Emits a distorted {@code ReferenceSignal} covering the 4 plain-English signal fixes:
 * <ol>
 *   <li>{@link Profile#JITTER} — fix with {@code Smoother}</li>
 *   <li>{@link Profile#WEAK_SIGNAL} — fix with {@code Math Multiply}</li>
 *   <li>{@link Profile#DRIFT} — fix with {@code Drift Blocker}</li>
 *   <li>{@link Profile#INTERFERENCE} — fix with {@code Wave Generator + Math Subtract}</li>
 * </ol>
 */
public final class ResonantCalibratorLogic {

    public static final double LOCK_CLARITY_THRESHOLD = 0.80;
    public static final double MAX_ERROR_FOR_CLARITY = 3.5;
    public static final double PROGRESS_GAIN_PER_TICK = 0.01;   // 100 ticks (5s) of clean lock
    public static final double PROGRESS_DECAY_PER_TICK = 0.0025;

    private ResonantCalibratorLogic() {}

    public enum Profile {
        JITTER(0, "JITTER", "Fix Jitter -> Smoother"),
        WEAK_SIGNAL(1, "WEAK_SIGNAL", "Fix Weak Signal -> Math Multiply (x4)"),
        DRIFT(2, "DRIFT", "Fix Drift -> Drift Blocker"),
        INTERFERENCE(3, "INTERFERENCE", "Fix Interference -> Wave Gen + Subtract");

        public final int index;
        public final String code;
        public final String hint;

        Profile(int index, String code, String hint) {
            this.index = index;
            this.code = code;
            this.hint = hint;
        }

        public static Profile byIndex(int idx) {
            Profile[] all = values();
            int safe = Math.floorMod(idx, all.length);
            return all[safe];
        }
    }

    public record StepResult(
            double referenceSignal,
            double targetSignal,
            double error,
            double clarity,
            boolean locked,
            double nextProgress,
            boolean completed
    ) {}

    /** Computes the clean target signal at {@code tick}. */
    public static double targetSignal(Profile profile, long tick) {
        return switch (profile) {
            case JITTER -> Math.sin(tick * 0.25) * 5.0;
            case WEAK_SIGNAL -> Math.sin(tick * 0.20) * 8.0;
            case DRIFT -> Math.sin(tick * 0.22) * 5.0;
            case INTERFERENCE -> Math.sin(tick * 0.18) * 5.0;
        };
    }

    /** Computes the distorted reference signal emitted by the Calibrator at {@code tick}. */
    public static double referenceSignal(Profile profile, long tick) {
        double clean = targetSignal(profile, tick);
        return switch (profile) {
            case JITTER -> clean + (((tick & 1L) == 0L) ? 2.4 : -2.4);
            case WEAK_SIGNAL -> clean * 0.25;
            case DRIFT -> clean + 6.5;
            case INTERFERENCE -> clean + Math.cos(tick * 0.54) * 3.5;
        };
    }

    /** Steps calibration clarity &amp; progress for one server tick. */
    public static StepResult step(
            Profile profile,
            long tick,
            double conditionedInput,
            double currentProgress,
            boolean hasWorkpiece
    ) {
        double target = targetSignal(profile, tick);
        double ref = referenceSignal(profile, tick);
        double safeIn = Double.isFinite(conditionedInput) ? conditionedInput : 0.0;
        double err = Math.abs(safeIn - target);
        double clarity = Math.max(0.0, Math.min(1.0, 1.0 - (err / MAX_ERROR_FOR_CLARITY)));
        boolean locked = clarity >= LOCK_CLARITY_THRESHOLD;

        double nextProg = Math.max(0.0, Math.min(1.0, Double.isFinite(currentProgress) ? currentProgress : 0.0));
        boolean completed = false;
        if (hasWorkpiece) {
            if (locked) {
                nextProg += PROGRESS_GAIN_PER_TICK;
                if (nextProg >= 1.0) {
                    nextProg = 0.0;
                    completed = true;
                }
            } else if (clarity < 0.50) {
                nextProg = Math.max(0.0, nextProg - PROGRESS_DECAY_PER_TICK);
            }
        } else {
            nextProg = 0.0;
        }
        return new StepResult(ref, target, err, clarity, locked, nextProg, completed);
    }

    public static String formatDiagnosis(Profile profile, double clarity) {
        if (clarity >= LOCK_CLARITY_THRESHOLD) {
            return String.format(Locale.ROOT, "LOCKED (%.0f%%)", clarity * 100.0);
        }
        return profile.hint;
    }
}
