package com.exotria.createbrasswire.core.kinetic;

/**
 * Pure-Java physics engine for the Harmonic Dynamo (Create-linked spinning electromagnet)
 * and Resonant Capacitor charging loop.
 *
 * <p>No {@code net.minecraft.*} imports are allowed here so resonance curves, magnetic
 * hysteresis, slew-rate eddy noise, Pure Field lock cycles, and closed-loop PID tracking
 * can all be unit-tested headlessly.
 */
public final class HarmonicDynamoLogic {

    public static final double BASE_TARGET_RPM = 64.0;
    public static final double RPM_DRIFT_PER_LOAD = 24.0;
    public static final double MIN_TARGET_RPM = 32.0;
    public static final double MAX_TARGET_RPM = 224.0;
    public static final double MAX_BUS_LOAD = 8.0;

    public static final double MAX_INPUT_RPM = 256.0;
    public static final double STOPPED_RPM_EPSILON = 0.05;

    public static final double PURE_FIELD_TOLERANCE = 0.02;
    public static final int PURE_FIELD_HOLD_TICKS = 60;
    public static final double PURE_FIELD_MIN_STRENGTH = 0.90;
    public static final double PURE_FIELD_MAX_NOISE = 0.12;
    public static final double PURE_YIELD_MULTIPLIER = 1.5;

    // Magnetic core inertia: flux lags slightly behind sudden shaft RPM jumps, rewarding PID damping.
    public static final double HYSTERESIS_RISE_ALPHA = 0.11;
    public static final double HYSTERESIS_FALL_ALPHA = 0.15;

    // Asymmetric narrow resonance Gaussian peak (slightly steeper on the starved side).
    public static final double SIGMA_LOW = 0.13;
    public static final double SIGMA_HIGH = 0.16;

    public static final double NEEDLE_FULL_SCALE_FRACTION = 0.25;
    public static final double NOISY_VISUAL_THRESHOLD = 0.30;

    public static final int CAPACITOR_MAX_CHARGE = 1000;
    public static final int CAPACITOR_CHARGE_PER_TICK = 10;
    public static final double CAPACITOR_LOAD_UNITS = 1.0;

    private HarmonicDynamoLogic() {}

    /** Discrete diegetic visual state driven onto the blockstate {@code field_state} property. */
    public enum VisualTier {
        OFF("off"),
        ACTIVE("active"),
        PURE("pure"),
        NOISY("noisy");

        private final String serializedName;

        VisualTier(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }
    }

    /** Inputs for a single server tick of the Harmonic Dynamo simulation. */
    public record DynamoStepInput(
            double prevFluxRpm,
            int prevPureCycleTicks,
            double actualRpm,
            boolean overStressed,
            double busLoad
    ) {}

    /** Result of a single server tick of the Harmonic Dynamo simulation. */
    public record DynamoStepResult(
            double fluxRpm,
            double targetRpm,
            double targetDelta,
            double fieldStrength,
            double fieldNoise,
            int pureCycleTicks,
            boolean pureField,
            boolean withinPureBand,
            double needleNormalized,
            VisualTier visualTier
    ) {}

    /** Clamps raw bus load into {@code [0, MAX_BUS_LOAD]}, treating non-finite values as 0. */
    public static double sanitizeBusLoad(double rawLoad) {
        if (!Double.isFinite(rawLoad) || rawLoad <= 0.0) {
            return 0.0;
        }
        return Math.min(MAX_BUS_LOAD, rawLoad);
    }

    /** Computes the load-shifted resonance sweet-spot RPM for a given bus load. */
    public static double computeTargetRpm(double rawLoad) {
        double load = sanitizeBusLoad(rawLoad);
        return clamp(BASE_TARGET_RPM + load * RPM_DRIFT_PER_LOAD, MIN_TARGET_RPM, MAX_TARGET_RPM);
    }

    /** Returns the yield multiplier applied to connected Etchers/Extractors under this field. */
    public static double yieldMultiplier(boolean pureField) {
        return pureField ? PURE_YIELD_MULTIPLIER : 1.0;
    }

    /**
     * Advances a slotted {@link com.exotria.createbrasswire.content.create.ResonantCapacitorItem}
     * charge value by one tick. Charging only progresses while {@code pureField} is locked.
     */
    public static int stepCapacitorCharge(int currentCharge, boolean pureField) {
        int clamped = Math.max(0, Math.min(CAPACITOR_MAX_CHARGE, currentCharge));
        if (!pureField || clamped >= CAPACITOR_MAX_CHARGE) {
            return clamped;
        }
        return Math.min(CAPACITOR_MAX_CHARGE, clamped + CAPACITOR_CHARGE_PER_TICK);
    }

    /**
     * Advances the Harmonic Dynamo magnetic field simulation by one tick (20 Hz).
     *
     * <p>Sign convention for {@code targetDelta}: {@code fluxRpm - targetRpm}, so negative means
     * spinning too slow, {@code 0} is locked on resonance, and positive means oversaturated.
     * That matches Brasswire's PID directly with {@code Setpoint = 0} and {@code Process = TargetDelta}
     * (Wait: negative error produces positive output delta to speed up).
     */
    public static DynamoStepResult step(DynamoStepInput input) {
        double prevFlux = Double.isFinite(input.prevFluxRpm()) && input.prevFluxRpm() > 0.0
                ? Math.min(MAX_INPUT_RPM, input.prevFluxRpm())
                : 0.0;
        int prevPureTicks = Math.max(0, Math.min(PURE_FIELD_HOLD_TICKS, input.prevPureCycleTicks()));
        double busLoad = sanitizeBusLoad(input.busLoad());
        double targetRpm = computeTargetRpm(busLoad);

        double absRpm = (input.overStressed() || !Double.isFinite(input.actualRpm()))
                ? 0.0
                : Math.min(MAX_INPUT_RPM, Math.abs(input.actualRpm()));

        // First-order magnetic hysteresis: coil flux rises slightly slower than it decays.
        double alpha = absRpm >= prevFlux ? HYSTERESIS_RISE_ALPHA : HYSTERESIS_FALL_ALPHA;
        double fluxRpm = prevFlux + (absRpm - prevFlux) * alpha;
        if (absRpm == 0.0 && fluxRpm < STOPPED_RPM_EPSILON) {
            fluxRpm = 0.0;
        }

        double targetDelta = fluxRpm - targetRpm;
        double relErr = targetDelta / targetRpm;

        boolean fluxStopped = fluxRpm <= STOPPED_RPM_EPSILON;
        double fieldStrength;
        double fieldNoise;
        if (fluxStopped) {
            fieldStrength = 0.0;
            fieldNoise = 0.0;
        } else {
            double sigma = relErr < 0.0 ? SIGMA_LOW : SIGMA_HIGH;
            double gaussian = Math.exp(-0.5 * (relErr / sigma) * (relErr / sigma));
            double rampFactor = Math.min(1.0, fluxRpm / (targetRpm * 0.35));
            fieldStrength = clamp(gaussian * rampFactor, 0.0, 1.0);

            double oversaturation = relErr > PURE_FIELD_TOLERANCE
                    ? Math.min(1.0, Math.pow((relErr - PURE_FIELD_TOLERANCE) / 0.28, 1.35))
                    : 0.0;
            double slewNoise = Math.min(0.65, Math.abs(absRpm - fluxRpm) / (targetRpm * 0.35)) * 0.75;
            double starvationRipple = relErr < -0.30
                    ? Math.min(0.35, (-0.30 - relErr) * 0.5)
                    : 0.0;
            fieldNoise = clamp(oversaturation + slewNoise + starvationRipple, 0.0, 1.0);
        }

        boolean withinPureBand = !input.overStressed()
                && absRpm > STOPPED_RPM_EPSILON
                && Math.abs(relErr) <= PURE_FIELD_TOLERANCE
                && fieldStrength >= PURE_FIELD_MIN_STRENGTH
                && fieldNoise <= PURE_FIELD_MAX_NOISE;

        int pureCycleTicks;
        if (input.overStressed() || absRpm <= STOPPED_RPM_EPSILON) {
            pureCycleTicks = 0;
        } else if (withinPureBand) {
            pureCycleTicks = Math.min(PURE_FIELD_HOLD_TICKS, prevPureTicks + 1);
        } else {
            pureCycleTicks = Math.max(0, prevPureTicks - 2);
        }

        boolean pureField = withinPureBand && pureCycleTicks >= PURE_FIELD_HOLD_TICKS;
        double needleNormalized = fluxStopped
                ? -1.0
                : clamp(relErr / NEEDLE_FULL_SCALE_FRACTION, -1.0, 1.0);

        VisualTier visualTier;
        if (fluxStopped) {
            visualTier = VisualTier.OFF;
        } else if (pureField) {
            visualTier = VisualTier.PURE;
        } else if (fieldNoise >= NOISY_VISUAL_THRESHOLD || input.overStressed()) {
            visualTier = VisualTier.NOISY;
        } else {
            visualTier = VisualTier.ACTIVE;
        }

        return new DynamoStepResult(
                fluxRpm,
                targetRpm,
                targetDelta,
                fieldStrength,
                fieldNoise,
                pureCycleTicks,
                pureField,
                withinPureBand,
                needleNormalized,
                visualTier
        );
    }

    // ---- Priority 4: Physical Variable Electromagnet Mode ----

    public static final double ELECTROMAGNET_MIN_RADIUS = 2.0;
    public static final double ELECTROMAGNET_MAX_RADIUS = 16.0;
    public static final double ELECTROMAGNET_DEFAULT_RADIUS = 8.0;
    public static final double ELECTROMAGNET_DEFAULT_MAX_VEL = 0.65;

    /** Clamps raw polarity wire input into {@code [-1.0, +1.0]} (0 = off, +1 = attract, -1 = repel). */
    public static double sanitizePolarity(double raw) {
        if (!Double.isFinite(raw) || Math.abs(raw) < 0.05) {
            return 0.0;
        }
        return clamp(raw, -1.0, 1.0);
    }

    public static double clampElectromagnetRadius(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return ELECTROMAGNET_DEFAULT_RADIUS;
        }
        return clamp(raw, ELECTROMAGNET_MIN_RADIUS, ELECTROMAGNET_MAX_RADIUS);
    }

    /**
     * Computes a bounded per-tick velocity delta ({@code Vec3d}) applied by the spinning Harmonic
     * Dynamo to an entity at {@code entityPos}. Positive {@code polarity} attracts toward
     * {@code dynamoPos}; negative repels. Whenever {@code fieldNoise > 0}, injects deterministic
     * surging and transverse shudder proportional to noise until PID restores {@code PureField}.
     */
    public static com.exotria.createbrasswire.core.value.Vec3d computeElectromagnetImpulse(
            com.exotria.createbrasswire.core.value.Vec3d dynamoPos,
            com.exotria.createbrasswire.core.value.Vec3d entityPos,
            double polarity,
            double fieldStrength,
            double fieldNoise,
            double radius,
            double maxVelocityPerTick,
            long gameTick
    ) {
        double pol = sanitizePolarity(polarity);
        if (pol == 0.0 || !Double.isFinite(fieldStrength) || fieldStrength <= 0.02
                || dynamoPos == null || entityPos == null) {
            return com.exotria.createbrasswire.core.value.Vec3d.ZERO;
        }
        double rad = clampElectromagnetRadius(radius);
        double dx = dynamoPos.x() - entityPos.x();
        double dy = dynamoPos.y() - entityPos.y();
        double dz = dynamoPos.z() - entityPos.z();
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq < 1e-4 || distSq > rad * rad) {
            return com.exotria.createbrasswire.core.value.Vec3d.ZERO;
        }
        double dist = Math.sqrt(distSq);
        double nx = dx / dist;
        double ny = dy / dist;
        double nz = dz / dist;

        // Smooth linear-quadratic radial falloff scaled by FieldStrength and Polarity
        double falloff = 1.0 - (dist / rad);
        double baseAccel = 0.095 * clamp(fieldStrength, 0.0, 1.0) * pol * (0.35 + 0.65 * falloff);

        // Fluctuating FieldNoise injects physical surging + lateral shudder!
        double noise = Double.isFinite(fieldNoise) ? clamp(fieldNoise, 0.0, 1.0) : 0.0;
        double surge = 1.0 + noise * 0.65 * Math.sin(gameTick * 0.85 + dist * 1.7);
        double jitterAmp = noise * 0.045 * clamp(fieldStrength, 0.0, 1.0) * falloff;
        double jx = jitterAmp * Math.cos(gameTick * 1.3 + entityPos.z());
        double jy = jitterAmp * 0.5 * Math.sin(gameTick * 1.1 + entityPos.x());
        double jz = jitterAmp * Math.sin(gameTick * 1.7 + entityPos.x());

        double vx = nx * baseAccel * surge + jx;
        double vy = ny * baseAccel * surge + jy;
        double vz = nz * baseAccel * surge + jz;

        // Server-config safety velocity clamp
        double cap = Double.isFinite(maxVelocityPerTick) && maxVelocityPerTick > 0.0
                ? Math.min(2.0, maxVelocityPerTick)
                : ELECTROMAGNET_DEFAULT_MAX_VEL;
        double mag = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (mag > cap) {
            double s = cap / mag;
            vx *= s;
            vy *= s;
            vz *= s;
        }
        return new com.exotria.createbrasswire.core.value.Vec3d(vx, vy, vz);
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
