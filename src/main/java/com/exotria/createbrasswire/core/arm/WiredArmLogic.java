package com.exotria.createbrasswire.core.arm;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.Collections;
import java.util.List;

/**
 * Pure-Java 2-segment inverse kinematics, mass-scaled slewing, and safety math for Priority 3
 * {@code Wired Articulated Arm} ({@code wired_articulated_arm}).
 */
public final class WiredArmLogic {

    public static final double BASE_MAX_REACH = 6.0;
    public static final double HIGH_SPEED_MAX_REACH = 8.0;
    public static final double BASE_SLEW_PER_SEC = 4.5;
    public static final double HIGH_SPEED_SLEW_PER_SEC = 10.0;
    public static final double AT_TARGET_EPSILON = 0.08;

    private WiredArmLogic() {}

    public enum ArmMode {
        ITEM(0, "Item"),
        BLOCK(1, "Block"),
        SUBLEVEL_GRAPPLE(2, "Sublevel Grapple");

        public final int id;
        public final String displayName;

        ArmMode(int id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        public static ArmMode fromId(int id) {
            return switch (Math.floorMod(id, 3)) {
                case 1 -> BLOCK;
                case 2 -> SUBLEVEL_GRAPPLE;
                default -> ITEM;
            };
        }
    }

    public record IkJoints(
            double baseYawRad,
            double shoulderPitchRad,
            double elbowPitchRad,
            Vec3d shoulderPos,
            Vec3d elbowPos,
            Vec3d tipPos,
            boolean reachable
    ) {}

    public record SlewResult(
            Vec3d nextPos,
            double positionError,
            boolean atTarget,
            double loadStrain
    ) {}

    /** Pure-Java slot summary for {@code Mode = 1} ({@code BLOCK}) container-to-block extraction. */
    public record ContainerSlotCandidate(
            int slotIndex,
            String itemId,
            boolean placeableBlockItem,
            java.util.Collection<String> itemTags
    ) {
        public ContainerSlotCandidate(int slotIndex, String itemId, boolean placeableBlockItem) {
            this(slotIndex, itemId, placeableBlockItem, Collections.emptySet());
        }
    }

    public static double maxReach(boolean highSpeed) {
        return highSpeed ? HIGH_SPEED_MAX_REACH : BASE_MAX_REACH;
    }

    /**
     * Converts a raw {@code TargetPos} (either arm-local or world-space when {@code worldCoords} is
     * enabled, e.g. from {@code BreachPos}) into a reach-clamped arm-local offset.
     */
    public static Vec3d resolveTargetOffset(Vec3d rawTarget, Vec3d armCenterWorld, boolean worldCoords, boolean highSpeed) {
        Vec3d local = rawTarget;
        if (worldCoords && rawTarget != null && armCenterWorld != null) {
            local = new Vec3d(
                    rawTarget.x() - armCenterWorld.x(),
                    rawTarget.y() - armCenterWorld.y(),
                    rawTarget.z() - armCenterWorld.z()
            );
        }
        return clampTargetOffset(local, maxReach(highSpeed));
    }

    /**
     * Selects the first container slot holding a placeable {@code BlockItem} that matches
     * {@code filter} (or any placeable {@code BlockItem} when {@code filter} is null/empty).
     * Returns {@code -1} when no valid replacement block is stocked so the arm asserts
     * {@code Blocked = 1} instead of lifting the supply container block itself.
     */
    public static int selectBlockSupplySlot(List<ContainerSlotCandidate> slots, MatchSpec filter) {
        if (slots == null || slots.isEmpty()) {
            return -1;
        }
        for (ContainerSlotCandidate cand : slots) {
            if (cand == null || !cand.placeableBlockItem() || cand.itemId() == null || cand.itemId().isEmpty()) {
                continue;
            }
            if (filter == null || filter.isEmpty() || filter.matches(
                    cand.itemId(),
                    cand.itemTags() != null ? cand.itemTags() : Collections.emptySet())) {
                return cand.slotIndex();
            }
        }
        return -1;
    }

    public static Vec3d clampTargetOffset(Vec3d desiredOffset, double maxReach) {
        if (desiredOffset == null) {
            return new Vec3d(0.0, 1.5, 0.0);
        }
        double limit = Math.max(1.0, maxReach);
        double len = Math.sqrt(
                desiredOffset.x() * desiredOffset.x()
                        + desiredOffset.y() * desiredOffset.y()
                        + desiredOffset.z() * desiredOffset.z()
        );
        if (!Double.isFinite(len) || len <= 1e-6) {
            return new Vec3d(0.0, 1.5, 0.0);
        }
        if (len <= limit) {
            return desiredOffset;
        }
        double scale = limit / len;
        return new Vec3d(desiredOffset.x() * scale, desiredOffset.y() * scale, desiredOffset.z() * scale);
    }

    public static boolean isSelfPosition(GridPos armPos, GridPos targetPos) {
        return armPos != null && armPos.equals(targetPos);
    }

    /** Advances {@code currentOffset} toward {@code targetOffset} with mass-scaled slew velocity. */
    public static SlewResult slewStep(
            Vec3d currentOffset,
            Vec3d targetOffset,
            boolean highSpeed,
            double speedScale,
            double payloadMass,
            double dtSec
    ) {
        Vec3d cur = currentOffset == null ? new Vec3d(0.0, 1.5, 0.0) : currentOffset;
        Vec3d tgt = clampTargetOffset(targetOffset, maxReach(highSpeed));
        double dx = tgt.x() - cur.x();
        double dy = tgt.y() - cur.y();
        double dz = tgt.z() - cur.z();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

        double mass = Math.max(0.0, Double.isFinite(payloadMass) ? payloadMass : 0.0);
        double strain = Math.max(0.0, Math.min(1.0, mass / (highSpeed ? 12.0 : 6.0)));

        if (dist <= AT_TARGET_EPSILON) {
            return new SlewResult(tgt, 0.0, true, strain);
        }

        double baseSpeed = highSpeed ? HIGH_SPEED_SLEW_PER_SEC : BASE_SLEW_PER_SEC;
        double mult = Double.isFinite(speedScale) ? Math.max(0.1, Math.min(2.0, speedScale)) : 1.0;
        double effSpeed = (baseSpeed * mult) / (1.0 + mass * 0.25);
        double stepDist = Math.max(0.0, dtSec) * effSpeed;

        if (stepDist >= dist) {
            return new SlewResult(tgt, 0.0, true, strain);
        }
        double f = stepDist / dist;
        Vec3d next = new Vec3d(cur.x() + dx * f, cur.y() + dy * f, cur.z() + dz * f);
        double rem = dist - stepDist;
        return new SlewResult(next, rem, rem <= AT_TARGET_EPSILON, strain);
    }

    /**
     * Analytical 2-segment inverse kinematics in arm-local space (base pedestal pivot at {@code (0, 0.5, 0)})
     * solving elbow-up shoulder &amp; elbow positions for smooth 60 FPS client rendering.
     */
    public static IkJoints solveIk(Vec3d localTarget, double maxReach) {
        Vec3d shoulder = new Vec3d(0.0, 0.5, 0.0);
        double segLen = Math.max(1.5, maxReach * 0.55); // two equal links covering > maxReach
        Vec3d tgt = localTarget == null ? new Vec3d(0.0, 1.5, 0.0) : localTarget;

        double dx = tgt.x() - shoulder.x();
        double dy = tgt.y() - shoulder.y();
        double dz = tgt.z() - shoulder.z();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        double dist = Math.sqrt(horiz * horiz + dy * dy);
        double maxSpan = segLen * 2.0 - 1e-4;
        boolean reachable = dist <= maxSpan;

        double clampedDist = Math.max(0.05, Math.min(maxSpan, dist));
        double baseYaw = horiz > 1e-5 ? Math.atan2(dx, dz) : 0.0;
        double targetAngle = Math.atan2(dy, Math.max(1e-5, horiz));

        // Law of cosines for equal-length 2-link arm (elbow-up solution)
        double cosHalf = Math.max(-1.0, Math.min(1.0, clampedDist / (2.0 * segLen)));
        double halfOffset = Math.acos(cosHalf);
        double shoulderPitch = targetAngle + halfOffset;
        double elbowPitch = targetAngle - halfOffset;

        double ex = shoulder.x() + Math.sin(baseYaw) * Math.cos(shoulderPitch) * segLen;
        double ey = shoulder.y() + Math.sin(shoulderPitch) * segLen;
        double ez = shoulder.z() + Math.cos(baseYaw) * Math.cos(shoulderPitch) * segLen;

        double tx = ex + Math.sin(baseYaw) * Math.cos(elbowPitch) * segLen;
        double ty = ey + Math.sin(elbowPitch) * segLen;
        double tz = ez + Math.cos(baseYaw) * Math.cos(elbowPitch) * segLen;

        return new IkJoints(
                baseYaw,
                shoulderPitch,
                elbowPitch,
                shoulder,
                new Vec3d(ex, ey, ez),
                new Vec3d(tx, ty, tz),
                reachable
        );
    }
}
