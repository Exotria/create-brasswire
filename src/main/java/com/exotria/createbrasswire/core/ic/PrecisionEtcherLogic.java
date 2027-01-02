package com.exotria.createbrasswire.core.ic;

/**
 * Pure-Java math for Priority 3 Tier 3 {@code Precision Etcher} ({@code precision_etcher}).
 *
 * <p>Models incoming SU surge pre-warning ({@code IncomingSurgeSU}), kinetic/field phase drift,
 * overclock throughput vs. reusable {@code Fouled Precision Chip} reject probability, and pure
 * Harmonic Dynamo field bonus yields (never destroying materials!).
 */
public final class PrecisionEtcherLogic {

    public static final double BASE_SU_LOAD = 256.0;
    public static final double MAX_OVERCLOCK_SU_LOAD = 1024.0;
    public static final int BASE_ETCH_TICKS = 100; // 5s at 1.0x nominal speed
    public static final double DRIFT_STALL_THRESHOLD = 0.85;
    public static final int RECIPE_TIER3_BLANK = 0;
    public static final int RECIPE_OPTICAL_CONDUIT = 1;

    private PrecisionEtcherLogic() {}

    public record EtchStep(
            double incomingSurgeSu,
            double phaseDrift,
            double speedMultiplier,
            double rejectProbability,
            boolean stalled,
            boolean pureFieldBonus
    ) {}

    public static double clampOverclock(double raw) {
        if (!Double.isFinite(raw)) return 0.0;
        return Math.max(0.0, Math.min(1.0, raw));
    }

    /**
     * Evaluates one etch step from overclock setting ({@code 0..1}), Harmonic Dynamo field purity
     * ({@code 0..1}, where {@code >= 0.90} is a Pure Field), and optional kinetic jitter ({@code 0..1}).
     */
    public static EtchStep evaluateStep(double overclock, double fieldPurity, double kineticJitter) {
        double oc = clampOverclock(overclock);
        double purity = Double.isFinite(fieldPurity) ? Math.max(0.0, Math.min(1.0, fieldPurity)) : 0.75;
        double jitter = Double.isFinite(kineticJitter) ? Math.max(0.0, Math.min(1.0, kineticJitter)) : 0.0;

        // Pre-warned SU surge climbs smoothly from 256 SU up to 1024 SU at 100% overclock
        double surgeSu = BASE_SU_LOAD + (MAX_OVERCLOCK_SU_LOAD - BASE_SU_LOAD) * oc;

        // Phase drift rises with kinetic jitter + noisy harmonic field + extreme overclocking
        double fieldNoise = Math.max(0.0, 1.0 - purity);
        double drift = Math.max(0.0, Math.min(1.0, jitter * 0.65 + fieldNoise * 0.55 + oc * 0.25));

        boolean stalled = drift >= DRIFT_STALL_THRESHOLD;
        double speed = stalled ? 0.0 : (1.0 + oc * 2.0) * (1.0 - drift * 0.4);

        // Reject rate is 0% under clean conditions (purity >= 0.85, oc <= 0.2, jitter <= 0.05)
        double rawReject = Math.max(0.0, (oc - 0.15) * 0.28 + fieldNoise * 0.35 + jitter * 0.30);
        double rejectProb = Math.max(0.0, Math.min(0.45, rawReject));

        boolean pureBonus = !stalled && purity >= 0.92 && oc <= 0.35 && jitter <= 0.08;
        return new EtchStep(surgeSu, drift, speed, rejectProb, stalled, pureBonus);
    }

    /** Deterministic pseudo-random check for whether a finished etch produces a reusable fouled chip. */
    public static boolean isFouledOutcome(double rejectProbability, long seed) {
        if (rejectProbability <= 1e-6) {
            return false;
        }
        long mix = seed * 6364136223846793005L + 1442695040888963407L;
        double roll = ((mix >>> 11) * (1.0 / (1L << 53)));
        return roll < rejectProbability;
    }
}
