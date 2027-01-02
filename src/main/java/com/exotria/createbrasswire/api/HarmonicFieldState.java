package com.exotria.createbrasswire.api;

import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic;

/**
 * Immutable snapshot of a Harmonic Dynamo's magnetic field bus state.
 * Exposed via {@link IHarmonicFieldProvider} and {@link BrasswireCapabilities#HARMONIC_FIELD}
 * for Resonance and Tier 3 machines (Precision Etcher, Resonant Calibrator, Dish, Speaker).
 */
public record HarmonicFieldState(
        double fieldStrength,
        double targetDelta,
        double fieldNoise,
        boolean pureField,
        double busLoad,
        double targetRpm
) {
    public static final HarmonicFieldState EMPTY = new HarmonicFieldState(
            0.0,
            -HarmonicDynamoLogic.BASE_TARGET_RPM,
            0.0,
            false,
            0.0,
            HarmonicDynamoLogic.BASE_TARGET_RPM
    );

    public boolean isActive() {
        return fieldStrength > 0.01;
    }

    public double yieldMultiplier() {
        return HarmonicDynamoLogic.yieldMultiplier(pureField);
    }

    public boolean isZeroRejectBonus() {
        return pureField;
    }
}
