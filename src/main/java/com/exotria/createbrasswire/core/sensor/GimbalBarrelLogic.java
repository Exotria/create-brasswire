package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java ballistics, cone-intercept, cooldown, and charge math for Priority 5C's 5 swappable
 * Tier 3 {@code Precision Point-Defense & Utility Barrels} that snap directly into
 * {@code Brass Gimbal Aimer} ({@code brass_gimbal_aimer}) with zero duplicate turret block.
 */
public final class GimbalBarrelLogic {

    private GimbalBarrelLogic() {}

    public enum BarrelKind {
        FLAK("gimbal_barrel_flak", "Point-Defense Flak Barrel", 18.0, 12.0, 12, 100, 8, 2),
        SEARCHLIGHT("gimbal_barrel_searchlight", "Brass Searchlight Barrel", 48.0, 8.0, 4, 100, 1, 2),
        GRAPPLE_NET("gimbal_barrel_grapple", "Grapple / Net Barrel", 28.0, 10.0, 25, 100, 12, 3),
        EXTINGUISHER("gimbal_barrel_extinguisher", "Potion / Extinguisher Barrel", 16.0, 18.0, 8, 100, 6, 3),
        RESONANT_EMITTER("gimbal_barrel_resonant", "Focused Resonant Emitter", 32.0, 9.0, 5, 100, 4, 3);

        private final String itemId;
        private final String displayName;
        private final double rangeMeters;
        private final double halfConeDeg;
        private final int cooldownTicks;
        private final int maxCharge;
        private final int fireCost;
        private final int regenPer4Hz;

        BarrelKind(String itemId, String displayName, double rangeMeters, double halfConeDeg,
                   int cooldownTicks, int maxCharge, int fireCost, int regenPer4Hz) {
            this.itemId = itemId;
            this.displayName = displayName;
            this.rangeMeters = rangeMeters;
            this.halfConeDeg = halfConeDeg;
            this.cooldownTicks = cooldownTicks;
            this.maxCharge = maxCharge;
            this.fireCost = fireCost;
            this.regenPer4Hz = regenPer4Hz;
        }

        public String itemId() { return itemId; }
        public String displayName() { return displayName; }
        public double rangeMeters() { return rangeMeters; }
        public double halfConeDeg() { return halfConeDeg; }
        public int cooldownTicks() { return cooldownTicks; }
        public int maxCharge() { return maxCharge; }
        public int fireCost() { return fireCost; }
        public int regenPer4Hz() { return regenPer4Hz; }

        public boolean isContinuous() {
            return this == SEARCHLIGHT || this == RESONANT_EMITTER;
        }
    }

    public record FireDecision(
            boolean shouldFire,
            int nextCharge,
            long nextLastFireTick
    ) {}

    /**
     * Evaluates whether a socketed barrel can fire on this tick, updating internal capacitor
     * charge cleanly while enforcing per-barrel cooldowns.
     */
    public static FireDecision evaluateFire(
            BarrelKind kind,
            boolean fireInput,
            int currentCharge,
            long lastFireTick,
            long gameTime
    ) {
        if (kind == null) {
            return new FireDecision(false, 0, lastFireTick);
        }
        int clamped = Math.max(0, Math.min(kind.maxCharge(), currentCharge));
        boolean cooldownReady = (gameTime - lastFireTick) >= kind.cooldownTicks();
        if (fireInput && cooldownReady && clamped >= kind.fireCost()) {
            return new FireDecision(true, clamped - kind.fireCost(), gameTime);
        }
        // Passive capacitor recharge when not actively firing
        int nextCharge = fireInput ? clamped : Math.min(kind.maxCharge(), clamped + kind.regenPer4Hz());
        return new FireDecision(false, nextCharge, lastFireTick);
    }

    /**
     * True when {@code targetPos} lies within {@code [0.5, rangeMeters]} and inside the angular
     * cone {@code halfConeDeg} around unit direction {@code aimDir} from {@code origin}.
     */
    public static boolean isPointInBarrelCone(
            Vec3d origin,
            Vec3d aimDir,
            Vec3d targetPos,
            double rangeMeters,
            double halfConeDeg
    ) {
        if (origin == null || aimDir == null || targetPos == null || rangeMeters <= 0.0) {
            return false;
        }
        double dx = targetPos.x() - origin.x();
        double dy = targetPos.y() - origin.y();
        double dz = targetPos.z() - origin.z();
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq < 0.25 || distSq > rangeMeters * rangeMeters) {
            return false;
        }
        double dist = Math.sqrt(distSq);
        double dirLen = Math.sqrt(aimDir.x() * aimDir.x() + aimDir.y() * aimDir.y() + aimDir.z() * aimDir.z());
        if (dirLen < 1e-6) {
            return false;
        }
        double dot = (dx * aimDir.x() + dy * aimDir.y() + dz * aimDir.z()) / (dist * dirLen);
        double cosHalf = Math.cos(Math.toRadians(Math.max(0.5, Math.min(89.0, halfConeDeg))));
        return dot >= cosHalf;
    }

    /** Computes a bounded pull velocity vector toward {@code gimbalOrigin} for the Grapple / Net barrel. */
    public static Vec3d computeGrapplePullVelocity(Vec3d gimbalOrigin, Vec3d entityPos, double strength) {
        if (gimbalOrigin == null || entityPos == null) return Vec3d.ZERO;
        double dx = gimbalOrigin.x() - entityPos.x();
        double dy = (gimbalOrigin.y() + 0.5) - entityPos.y();
        double dz = gimbalOrigin.z() - entityPos.z();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0) return Vec3d.ZERO;
        double s = Math.max(0.1, Math.min(0.85, Double.isFinite(strength) ? strength : 0.45));
        return new Vec3d((dx / len) * s, Math.min(0.35, (dy / len) * s + 0.12), (dz / len) * s);
    }

    public static double clampResonantFrequency(double freqHz) {
        if (!Double.isFinite(freqHz) || freqHz <= 0.0) return 28_000.0;
        return Math.max(4.0, Math.min(64_000.0, freqHz));
    }
}
