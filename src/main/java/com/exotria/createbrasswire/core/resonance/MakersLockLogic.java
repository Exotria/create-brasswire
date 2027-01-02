package com.exotria.createbrasswire.core.resonance;

/**
 * Pure-Java puzzle lock math for Priority 5B {@code Makers Supply Caches} (Tier 1–2 Logic Locks)
 * and {@code Harmonic Vaults} (Tier 2–3 Acoustic Lockpicking).
 */
public final class MakersLockLogic {

    public static final double HOLD_DURATION_SEC = 5.0;
    public static final double CACHE_TOLERANCE = 0.55;
    public static final double VAULT_MIN_ACOUSTIC_AMP = 0.45;
    public static final double DECAY_RATE_PER_SEC = 0.35;

    private MakersLockLogic() {}

    public enum CacheFormula {
        SUM(0, "A + B"),
        ABS_DIFF(1, "Abs(A - B)"),
        CLAMP_DOUBLE(2, "Clamp(A * 2, 0, 100)"),
        AVERAGE(3, "(A + B) / 2"),
        MAX_AB(4, "Max(A, B)");

        public final int id;
        public final String plateText;

        CacheFormula(int id, String plateText) {
            this.id = id;
            this.plateText = plateText;
        }

        public double evaluate(double a, double b) {
            return switch (this) {
                case SUM -> a + b;
                case ABS_DIFF -> Math.abs(a - b);
                case CLAMP_DOUBLE -> Math.max(0.0, Math.min(100.0, a * 2.0));
                case AVERAGE -> (a + b) * 0.5;
                case MAX_AB -> Math.max(a, b);
            };
        }

        public static CacheFormula fromId(int id) {
            CacheFormula[] vals = values();
            return vals[Math.floorMod(id, vals.length)];
        }
    }

    public record PinPair(double a, double b) {}

    public record LockStep(double nextProgress, boolean matchedNow, boolean unlockedNow) {}

    /** Generates smoothly drifting live A/B values so a static constant cannot bypass the Logic Lock. */
    public static PinPair sampleDriftingPins(long seed, long gameTick) {
        double t = (gameTick + (seed & 0xFFFFL)) * 0.025;
        double a = Math.round((25.0 + 35.0 * Math.sin(t)) * 10.0) / 10.0;
        double b = Math.round((20.0 + 30.0 * Math.cos(t * 0.73 + 1.1)) * 10.0) / 10.0;
        return new PinPair(a, b);
    }

    public static LockStep stepCacheLock(
            CacheFormula formula,
            double a,
            double b,
            double unlockIn,
            double currentProgress,
            double dtSec
    ) {
        double expected = formula.evaluate(a, b);
        boolean matched = Double.isFinite(unlockIn) && Math.abs(unlockIn - expected) <= CACHE_TOLERANCE;
        return advanceHold(matched, currentProgress, dtSec);
    }

    /** Generates a slowly drifting ultrasonic chord target frequency (22–46 kHz) for a Harmonic Vault. */
    public static double sampleVaultTargetFreqHz(long seed, long gameTick) {
        double base = 24000.0 + Math.floorMod((int) (seed * 31L), 200) * 100.0;
        double drift = Math.sin((gameTick + (seed & 0xFFFL)) * 0.01) * 450.0;
        return Math.round((base + drift) * 10.0) / 10.0;
    }

    public static LockStep stepVaultLock(double matchedAcousticAmplitude, double currentProgress, double dtSec) {
        boolean matched = Double.isFinite(matchedAcousticAmplitude) && matchedAcousticAmplitude >= VAULT_MIN_ACOUSTIC_AMP;
        return advanceHold(matched, currentProgress, dtSec);
    }

    private static LockStep advanceHold(boolean matched, double currentProgress, double dtSec) {
        double dt = Double.isFinite(dtSec) && dtSec > 0.0 ? Math.min(dtSec, 2.0) : 0.0;
        double prog = Double.isFinite(currentProgress) ? Math.max(0.0, Math.min(1.0, currentProgress)) : 0.0;
        if (matched) {
            prog = Math.min(1.0, prog + (dt / HOLD_DURATION_SEC));
        } else {
            prog = Math.max(0.0, prog - (dt * DECAY_RATE_PER_SEC));
        }
        return new LockStep(prog, matched, prog >= 1.0 - 1e-6);
    }
}
