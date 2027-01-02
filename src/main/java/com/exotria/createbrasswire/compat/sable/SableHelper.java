package com.exotria.createbrasswire.compat.sable;

import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.sable.SpaceTransform;
import com.exotria.createbrasswire.core.value.Vec3d;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;

/**
 * Thin wrapper around {@link SableCompanion} (safe no-op defaults when Sable is not installed),
 * bridging Minecraft/Sable sublevel poses onto pure-Java {@link SpaceTransform}.
 */
public final class SableHelper {
    private SableHelper() {}

    /**
     * Telemetry snapshot for a block position inside either the main world or a Sable sublevel.
     */
    public record TelemetrySnapshot(
            boolean inSubLevel,
            Vec3d globalPosition,
            Vec3d velocityBlocksPerTick,
            OrientationMath.EulerAngles orientation,
            Vec3d angularVelocityDegPerSec,
            String subLevelName,
            Vec3d localVelocityBlocksPerTick,
            com.exotria.createbrasswire.core.value.TargetRef subLevelTarget
    ) {
        public TelemetrySnapshot(
                boolean inSubLevel,
                Vec3d globalPosition,
                Vec3d velocityBlocksPerTick,
                OrientationMath.EulerAngles orientation,
                Vec3d angularVelocityDegPerSec,
                String subLevelName
        ) {
            this(inSubLevel, globalPosition, velocityBlocksPerTick, orientation, angularVelocityDegPerSec,
                    subLevelName,
                    OrientationMath.worldVectorToLocal(orientation, velocityBlocksPerTick),
                    com.exotria.createbrasswire.core.value.TargetRef.EMPTY);
        }
    }

    public static double distanceSquared(Level level, Vec3 a, Vec3 b) {
        if (level == null) {
            return a.distanceToSqr(b);
        }
        return SableCompanion.INSTANCE.distanceSquaredWithSubLevels(level, a, b);
    }

    public static double distanceSquared(Level level, BlockPos a, BlockPos b) {
        return distanceSquared(level, Vec3.atCenterOf(a), Vec3.atCenterOf(b));
    }

    public static Vec3 projectToGlobal(Level level, Vec3 localPos) {
        if (level == null) {
            return localPos;
        }
        return SableCompanion.INSTANCE.projectOutOfSubLevel(level, localPos);
    }

    public static Vec3 projectToGlobal(Level level, BlockPos pos) {
        return projectToGlobal(level, Vec3.atCenterOf(pos));
    }

    /**
     * Builds a pure-Java {@link SpaceTransform} representing the coordinate frame containing
     * {@code referencePos}. Returns {@link SpaceTransform#IDENTITY} when in the main world or
     * when Sable is not active for this position.
     */
    public static SpaceTransform getSpaceTransform(Level level, BlockPos referencePos) {
        if (level == null || referencePos == null) {
            return SpaceTransform.IDENTITY;
        }
        SubLevelAccess access = getContaining(level, referencePos);
        if (access == null || access.logicalPose() == null) {
            return SpaceTransform.IDENTITY;
        }
        Pose3dc pose = access.logicalPose();
        Vec3 refLocalCenter = Vec3.atCenterOf(referencePos);
        Vec3 refGlobalCenter = pose.transformPosition(refLocalCenter);
        Quaterniondc q = pose.orientation();
        double qx = q != null ? q.x() : 0.0;
        double qy = q != null ? q.y() : 0.0;
        double qz = q != null ? q.z() : 0.0;
        double qw = q != null ? q.w() : 1.0;
        return SpaceTransform.of(
                new Vec3d(refLocalCenter.x, refLocalCenter.y, refLocalCenter.z),
                new Vec3d(refGlobalCenter.x, refGlobalCenter.y, refGlobalCenter.z),
                qx, qy, qz, qw
        );
    }

    /**
     * Projects a global world-space position into the coordinate frame containing {@code referencePos}.
     * When {@code referencePos} is in the main world (not a Sable sublevel), returns {@code globalPos}.
     */
    public static Vec3 projectGlobalToLocal(Level level, BlockPos referencePos, Vec3 globalPos) {
        if (level == null || referencePos == null || globalPos == null) {
            return globalPos;
        }
        SpaceTransform transform = getSpaceTransform(level, referencePos);
        if (transform.isIdentity()) {
            return globalPos;
        }
        Vec3d local = transform.worldPointToLocal(new Vec3d(globalPos.x, globalPos.y, globalPos.z));
        return new Vec3(local.x(), local.y(), local.z());
    }

    /**
     * Projects a position stored in {@code fromRef}'s coordinate frame into {@code toRef}'s
     * coordinate frame. Returns {@code posInFromFrame} unchanged when both positions share a frame.
     */
    public static Vec3 projectBetweenFrames(Level level, BlockPos fromRef, Vec3 posInFromFrame, BlockPos toRef) {
        if (level == null || fromRef == null || toRef == null || posInFromFrame == null
                || isSameFrame(level, fromRef, toRef)) {
            return posInFromFrame;
        }
        return projectGlobalToLocal(level, toRef, projectToGlobal(level, posInFromFrame));
    }

    /**
     * Rotates a direction/velocity vector from {@code referencePos}'s local frame into world space.
     */
    public static Vec3 localDirToGlobal(Level level, BlockPos referencePos, Vec3 localDir) {
        if (localDir == null) {
            return Vec3.ZERO;
        }
        SpaceTransform transform = getSpaceTransform(level, referencePos);
        if (transform.isIdentity()) {
            return localDir;
        }
        Vec3d world = transform.localDirectionToWorld(new Vec3d(localDir.x, localDir.y, localDir.z));
        return new Vec3(world.x(), world.y(), world.z());
    }

    /**
     * Rotates a direction/velocity vector from host world space into {@code referencePos}'s local frame.
     */
    public static Vec3 globalDirToLocal(Level level, BlockPos referencePos, Vec3 globalDir) {
        if (globalDir == null) {
            return Vec3.ZERO;
        }
        SpaceTransform transform = getSpaceTransform(level, referencePos);
        if (transform.isIdentity()) {
            return globalDir;
        }
        Vec3d local = transform.worldDirectionToLocal(new Vec3d(globalDir.x, globalDir.y, globalDir.z));
        return new Vec3(local.x(), local.y(), local.z());
    }

    public static SubLevelAccess getContaining(Level level, BlockPos pos) {
        if (level == null) {
            return null;
        }
        return SableCompanion.INSTANCE.getContaining(level, pos);
    }

    public static boolean isInSubLevel(Level level, BlockPos pos) {
        return getContaining(level, pos) != null;
    }

    public static boolean isInPlotGrid(Level level, BlockPos pos) {
        return level != null && pos != null && SableCompanion.INSTANCE.isInPlotGrid(level, pos);
    }

    public static boolean isSameFrame(Level level, BlockPos a, BlockPos b) {
        SubLevelAccess sa = getContaining(level, a);
        SubLevelAccess sb = getContaining(level, b);
        if (sa == null && sb == null) {
            return true;
        }
        return sa != null && sa.equals(sb);
    }

    /**
     * Reads full world-projected position, velocity (blocks/tick), and 3D orientation telemetry
     * for {@code pos}. Safely returns static world coordinates & zero motion when not on a sublevel.
     */
    public static TelemetrySnapshot sampleTelemetry(Level level, BlockPos pos) {
        Vec3 localCenter = Vec3.atCenterOf(pos);
        if (level == null) {
            return new TelemetrySnapshot(
                    false,
                    new Vec3d(localCenter.x, localCenter.y, localCenter.z),
                    Vec3d.ZERO,
                    OrientationMath.EulerAngles.ZERO,
                    Vec3d.ZERO,
                    ""
            );
        }

        SubLevelAccess access = getContaining(level, pos);
        Vec3 globalPos = projectToGlobal(level, localCenter);
        if (access == null) {
            return new TelemetrySnapshot(
                    false,
                    new Vec3d(globalPos.x, globalPos.y, globalPos.z),
                    Vec3d.ZERO,
                    OrientationMath.EulerAngles.ZERO,
                    Vec3d.ZERO,
                    ""
            );
        }

        Pose3dc currentPose = access.logicalPose();
        Pose3dc lastPose = access.lastPose();

        // Velocity in blocks/tick from SableCompanion (with finite-difference fallback)
        Vec3 vel = SableCompanion.INSTANCE.getVelocity(level, access, localCenter);
        if (vel == null && currentPose != null && lastPose != null) {
            Vec3 cur = currentPose.transformPosition(localCenter);
            Vec3 prev = lastPose.transformPosition(localCenter);
            vel = cur.subtract(prev);
        }
        Vec3d velTick = vel == null ? Vec3d.ZERO : new Vec3d(vel.x, vel.y, vel.z);

        OrientationMath.EulerAngles angles = OrientationMath.EulerAngles.ZERO;
        Vec3d angVel = Vec3d.ZERO;
        Vec3d localVelTick = velTick;
        if (currentPose != null && currentPose.orientation() != null) {
            Quaterniondc q = currentPose.orientation();
            angles = OrientationMath.fromQuaternion(q.x(), q.y(), q.z(), q.w());
            localVelTick = OrientationMath.worldVectorToLocal(q.x(), q.y(), q.z(), q.w(), velTick);
            if (lastPose != null && lastPose.orientation() != null) {
                Quaterniondc lq = lastPose.orientation();
                angVel = OrientationMath.bodyAngularVelocityDegPerSec(
                        lq.x(), lq.y(), lq.z(), lq.w(),
                        q.x(), q.y(), q.z(), q.w(),
                        1.0
                );
            }
        }

        String name = access.getName() != null ? access.getName() : "";
        String dimId = level.dimension().location().toString();
        com.exotria.createbrasswire.core.value.TargetRef subTarget =
                access.getUniqueId() != null
                        ? com.exotria.createbrasswire.core.value.TargetRef.ofSublevel(access.getUniqueId(), dimId, name)
                        : com.exotria.createbrasswire.core.value.TargetRef.EMPTY;
        return new TelemetrySnapshot(
                true,
                new Vec3d(globalPos.x, globalPos.y, globalPos.z),
                velTick,
                angles,
                angVel,
                name,
                localVelTick,
                subTarget
        );
    }

    /** Counts active Sable sublevels intersecting a sphere/box of {@code radius} blocks around {@code center}. */
    public static int countNearbySublevels(Level level, BlockPos center, double radius) {
        if (level == null || center == null) {
            return 0;
        }
        double r = Math.max(1.0, radius);
        net.minecraft.world.phys.AABB aabb = new net.minecraft.world.phys.AABB(center).inflate(r);
        int count = 0;
        for (SubLevelAccess ignored : SableCompanion.INSTANCE.getAllIntersecting(
                level, new dev.ryanhcode.sable.companion.math.BoundingBox3d(aabb))) {
            count++;
        }
        return count;
    }
}
