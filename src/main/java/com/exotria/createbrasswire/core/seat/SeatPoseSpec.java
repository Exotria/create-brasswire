package com.exotria.createbrasswire.core.seat;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java pose, rider offset, dismount offset, and steam rules shared by all four
 * Create: Brasswire custom stylish seats.
 */
public final class SeatPoseSpec {

    public enum BrasswireSeatStyle {
        CLAWFOOT_BATHTUB(
                "clawfoot_bathtub",
                false,
                -0.22,
                -0.12,
                0.0,
                1.1,
                0.35,
                true,
                false
        ),
        BRASS_CONTAINMENT_POD(
                "brass_containment_pod",
                true,
                0.156,
                0.06,
                1.05,
                0.0,
                0.1,
                true,
                true
        ),
        AVIATOR_CAPTAIN_CHAIR(
                "aviator_captain_chair",
                false,
                0.14,
                0.06,
                0.95,
                0.0,
                0.15,
                false,
                false
        ),
        BUCKET_SEAT(
                "bucket_seat",
                false,
                0.06,
                0.05,
                0.95,
                0.0,
                0.15,
                false,
                false
        );

        private final String id;
        private final boolean standingPose;
        private final double yOffset;
        private final double forwardOffset;
        private final double dismountForward;
        private final double dismountSide;
        private final double dismountY;
        private final boolean multiBlock;
        private final boolean verticalMultiBlock;

        BrasswireSeatStyle(
                String id,
                boolean standingPose,
                double yOffset,
                double forwardOffset,
                double dismountForward,
                double dismountSide,
                double dismountY,
                boolean multiBlock,
                boolean verticalMultiBlock
        ) {
            this.id = id;
            this.standingPose = standingPose;
            this.yOffset = yOffset;
            this.forwardOffset = forwardOffset;
            this.dismountForward = dismountForward;
            this.dismountSide = dismountSide;
            this.dismountY = dismountY;
            this.multiBlock = multiBlock;
            this.verticalMultiBlock = verticalMultiBlock;
        }

        public String id() {
            return id;
        }

        public boolean standingPose() {
            return standingPose;
        }

        public double yOffset() {
            return yOffset;
        }

        public double forwardOffset() {
            return forwardOffset;
        }

        public double dismountForward() {
            return dismountForward;
        }

        public double dismountSide() {
            return dismountSide;
        }

        public double dismountY() {
            return dismountY;
        }

        public boolean multiBlock() {
            return multiBlock;
        }

        public boolean verticalMultiBlock() {
            return verticalMultiBlock;
        }

        /**
         * Rotates local {@code (0, yOffset, forwardOffset)} by Minecraft horizontal yaw degrees
         * ({@code South=0 -> +Z}, {@code West=90 -> -X}, {@code North=180 -> -Z}, {@code East=270 -> +X}).
         */
        public Vec3d computeRiderOffset(double facingYawDeg) {
            return rotateHorizontal(0.0, yOffset, forwardOffset, facingYawDeg);
        }

        /**
         * Rotates local {@code (dismountSide, dismountY, dismountForward)} by Minecraft horizontal yaw degrees.
         */
        public Vec3d computeDismountOffset(double facingYawDeg) {
            return rotateHorizontal(dismountSide, dismountY, dismountForward, facingYawDeg);
        }

        public static BrasswireSeatStyle byOrdinal(int ord) {
            BrasswireSeatStyle[] vals = values();
            if (ord < 0 || ord >= vals.length) {
                return AVIATOR_CAPTAIN_CHAIR;
            }
            return vals[ord];
        }

        public static BrasswireSeatStyle byId(String id) {
            if (id == null || id.isEmpty()) {
                return AVIATOR_CAPTAIN_CHAIR;
            }
            for (BrasswireSeatStyle s : values()) {
                if (s.id.equalsIgnoreCase(id)) {
                    return s;
                }
            }
            return AVIATOR_CAPTAIN_CHAIR;
        }
    }

    private SeatPoseSpec() {}

    /**
     * Minecraft horizontal rotation helper:
     * local {@code +Z} is forward (facing direction), local {@code +X} is left relative to forward
     * (at yaw=0°/South, forward is +Z and right is -X; rotating by yaw gives right/left consistently).
     */
    public static Vec3d rotateHorizontal(double side, double y, double forward, double facingYawDeg) {
        double rad = Math.toRadians(facingYawDeg);
        double sin = Math.sin(rad);
        double cos = Math.cos(rad);
        double dx = -sin * forward + cos * side;
        double dz = cos * forward + sin * side;
        return new Vec3d(cleanZero(dx), cleanZero(y), cleanZero(dz));
    }

    /** Returns true when a filled Clawfoot Bathtub rests above an active heat source. */
    public static boolean shouldEmitBathtubSteam(boolean filled, boolean heatedBelow) {
        return filled && heatedBelow;
    }

    private static double cleanZero(double v) {
        return Math.abs(v) < 1e-12 ? 0.0 : v;
    }
}
