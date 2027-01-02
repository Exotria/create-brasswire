package com.exotria.createbrasswire.core.weather;

/**
 * Pure-Java charge, grounding, and storm-bottling physics for Priority 6
 * {@code Atmospheric Lightning Harvester & Storm Battery} ({@code lightning_harvester}).
 */
public final class LightningHarvesterLogic {

    public static final double MAX_CHARGE = 1000.0;
    public static final double BOTTLE_COST = 250.0;
    public static final double STRIKE_GAIN = 400.0;
    public static final double STORM_AMBIENT_PER_SEC = 20.0;
    public static final double RAIN_AMBIENT_PER_SEC = 3.0;
    public static final double PASSIVE_DECAY_PER_SEC = 1.5;
    public static final double GROUND_BLEED_PER_SEC = 120.0;
    public static final double OVERLOAD_THRESHOLD = 950.0;

    private LightningHarvesterLogic() {}

    public record HarvesterStep(
            double nextCharge,
            double chargeRatio,
            double surgePower,
            boolean overloaded,
            boolean bottleReady
    ) {}

    public static HarvesterStep step(
            double currentCharge,
            boolean grounded,
            boolean skyVisible,
            boolean isRaining,
            boolean isThundering,
            boolean lightningStrike,
            double dtSec
    ) {
        double dt = Double.isFinite(dtSec) && dtSec > 0.0 ? Math.min(dtSec, 5.0) : 0.0;
        double charge = Double.isFinite(currentCharge) ? Math.max(0.0, Math.min(MAX_CHARGE, currentCharge)) : 0.0;

        if (grounded) {
            charge = Math.max(0.0, charge - GROUND_BLEED_PER_SEC * dt);
            return new HarvesterStep(charge, charge / MAX_CHARGE, 0.0, false, charge >= BOTTLE_COST);
        }

        if (skyVisible && isThundering) {
            charge += STORM_AMBIENT_PER_SEC * dt;
            if (lightningStrike) {
                charge += STRIKE_GAIN;
            }
        } else if (skyVisible && isRaining) {
            charge += RAIN_AMBIENT_PER_SEC * dt;
        } else {
            charge = Math.max(0.0, charge - PASSIVE_DECAY_PER_SEC * dt);
        }

        boolean overloaded = charge >= OVERLOAD_THRESHOLD;
        if (charge > MAX_CHARGE) {
            charge = MAX_CHARGE;
        }

        double ratio = charge / MAX_CHARGE;
        // Rotational surge potential (up to 1024 SU equivalent when fully charged)
        double surgePower = Math.round(ratio * 1024.0 * 10.0) / 10.0;
        return new HarvesterStep(charge, ratio, surgePower, overloaded, charge >= BOTTLE_COST);
    }

    public static double deductBottleCharge(double currentCharge) {
        if (!Double.isFinite(currentCharge) || currentCharge < BOTTLE_COST) {
            return Math.max(0.0, Double.isFinite(currentCharge) ? currentCharge : 0.0);
        }
        return currentCharge - BOTTLE_COST;
    }
}
