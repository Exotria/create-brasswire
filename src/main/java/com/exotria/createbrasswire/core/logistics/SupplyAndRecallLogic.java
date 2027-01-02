package com.exotria.createbrasswire.core.logistics;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java trajectory, range, and safety validation math for Priority 5C:
 * <ol>
 *   <li><b>Orbital / Pneumatic Supply Drop Pods</b> ({@code brass_signal_flare} +
 *       {@code brass_launch_mortar}): range-clamped ballistic drop timing with strict zero-chunk-load
 *       safety.</li>
 *   <li><b>Emergency Recall / Phase-Locked Ejector</b> ({@code brass_recall_pod}): crystal-fueled
 *       opt-in cross-dimensional player rescue with cooldown &amp; privacy validation.</li>
 * </ol>
 */
public final class SupplyAndRecallLogic {

    public static final double DEFAULT_MORTAR_RANGE = 256.0;
    public static final double MAX_MORTAR_RANGE = 512.0;
    public static final int MORTAR_COOLDOWN_TICKS = 60;
    public static final int RECALL_COOLDOWN_TICKS = 100;

    private SupplyAndRecallLogic() {}

    public enum DropStatus {
        READY,
        LAUNCHED,
        FAULT_EMPTY_BAY,
        FAULT_OUT_OF_RANGE,
        FAULT_TARGET_UNLOADED,
        FAULT_COOLDOWN
    }

    public record SupplyDropPlan(
            DropStatus status,
            double distanceMeters,
            int flightTicks,
            String message
    ) {}

    public enum RecallStatus {
        SUCCESS,
        FAULT_NO_CRYSTAL,
        FAULT_NO_TARGET,
        FAULT_PLAYER_OFFLINE,
        FAULT_PRIVACY_MUTED,
        FAULT_COOLDOWN
    }

    public record RecallDecision(
            RecallStatus status,
            boolean shouldTeleport,
            boolean consumeCrystal,
            String message
    ) {}

    public static double clampMortarRange(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) return DEFAULT_MORTAR_RANGE;
        return Math.max(16.0, Math.min(MAX_MORTAR_RANGE, raw));
    }

    /**
     * Validates a Supply Drop launch without force-loading any chunk.
     */
    public static SupplyDropPlan planSupplyDrop(
            Vec3d mortarPos,
            Vec3d targetPos,
            double maxRange,
            int totalItemsInBay,
            boolean targetChunkLoaded,
            long ticksSinceLastLaunch
    ) {
        if (ticksSinceLastLaunch < MORTAR_COOLDOWN_TICKS) {
            return new SupplyDropPlan(DropStatus.FAULT_COOLDOWN, 0.0, 0, "Mortar recharging pressure...");
        }
        if (totalItemsInBay <= 0) {
            return new SupplyDropPlan(DropStatus.FAULT_EMPTY_BAY, 0.0, 0, "Supply bay empty!");
        }
        if (mortarPos == null || targetPos == null) {
            return new SupplyDropPlan(DropStatus.FAULT_OUT_OF_RANGE, 0.0, 0, "Invalid target coordinates.");
        }
        double dx = targetPos.x() - mortarPos.x();
        double dy = targetPos.y() - mortarPos.y();
        double dz = targetPos.z() - mortarPos.z();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double cap = clampMortarRange(maxRange);
        if (dist > cap) {
            return new SupplyDropPlan(DropStatus.FAULT_OUT_OF_RANGE, dist, 0,
                    "Target out of range (" + Math.round(dist) + "m > " + Math.round(cap) + "m).");
        }
        if (!targetChunkLoaded) {
            return new SupplyDropPlan(DropStatus.FAULT_TARGET_UNLOADED, dist, 0,
                    "Drop zone chunk not loaded — launch aborted safely.");
        }
        // 1.5s .. 4.5s (30 .. 90 ticks) smooth parachute descent window
        int flightTicks = Math.max(30, Math.min(90, (int) Math.round(30.0 + (dist / cap) * 60.0)));
        return new SupplyDropPlan(DropStatus.LAUNCHED, dist, flightTicks,
                "Capsule launched! ETA " + String.format(java.util.Locale.ROOT, "%.1fs", flightTicks / 20.0));
    }

    /**
     * Validates an Emergency Recall trigger: requires a crystal, an online target player,
     * opt-in consent (bound to pod OR carrying unmuted transponder), and satisfied cooldown.
     */
    public static RecallDecision evaluateRecall(
            boolean hasCrystal,
            boolean hasBoundTarget,
            boolean playerOnline,
            boolean playerConsentAllowed,
            long ticksSinceLastRecall
    ) {
        if (ticksSinceLastRecall < RECALL_COOLDOWN_TICKS) {
            return new RecallDecision(RecallStatus.FAULT_COOLDOWN, false, false, "Phase Ejector recharging...");
        }
        if (!hasBoundTarget) {
            return new RecallDecision(RecallStatus.FAULT_NO_TARGET, false, false, "No player bound to Recall Pod.");
        }
        if (!hasCrystal) {
            return new RecallDecision(RecallStatus.FAULT_NO_CRYSTAL, false, false, "Insert Resonance Crystal / Storm-Charge!");
        }
        if (!playerOnline) {
            return new RecallDecision(RecallStatus.FAULT_PLAYER_OFFLINE, false, false, "Bound pilot offline.");
        }
        if (!playerConsentAllowed) {
            return new RecallDecision(RecallStatus.FAULT_PRIVACY_MUTED, false, false, "Recall blocked: pilot transponder muted.");
        }
        return new RecallDecision(RecallStatus.SUCCESS, true, true, "Emergency Recall complete — pilot secured in pod!");
    }
}
