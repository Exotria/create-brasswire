package com.exotria.createbrasswire.compat.sable;

import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;

/**
 * Thin wrapper around {@link SableCompanion} (safe no-op defaults when Sable is not installed).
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
            String subLevelName
    ) {}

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
     * Projects a global world-space position into the coordinate frame containing {@code referencePos}.
     * When {@code referencePos} is in the main world (not a Sable sublevel), returns {@code globalPos}.
     */
    public static Vec3 projectGlobalToLocal(Level level, BlockPos referencePos, Vec3 globalPos) {
        if (level == null || referencePos == null || globalPos == null) {
            return globalPos;
        }
        SubLevelAccess access = getContaining(level, referencePos);
        if (access == null || access.logicalPose() == null) {
            return globalPos;
        }
        Pose3dc pose = access.logicalPose();
        Vec3 refLocalCenter = Vec3.atCenterOf(referencePos);
        Vec3 refGlobalCenter = pose.transformPosition(refLocalCenter);
        Vec3 deltaGlobal = globalPos.subtract(refGlobalCenter);
        Quaterniondc q = pose.orientation();
        if (q != null) {
            org.joml.Vector3d localDelta = new org.joml.Vector3d(deltaGlobal.x, deltaGlobal.y, deltaGlobal.z);
            q.transformInverse(localDelta);
            return refLocalCenter.add(localDelta.x, localDelta.y, localDelta.z);
        }
        return refLocalCenter.add(deltaGlobal);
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
        if (currentPose != null && currentPose.orientation() != null) {
            Quaterniondc q = currentPose.orientation();
            angles = OrientationMath.fromQuaternion(q.x(), q.y(), q.z(), q.w());
            if (lastPose != null && lastPose.orientation() != null) {
                Quaterniondc lq = lastPose.orientation();
                angVel = OrientationMath.angularVelocityDegPerSec(
                        lq.x(), lq.y(), lq.z(), lq.w(),
                        q.x(), q.y(), q.z(), q.w(),
                        1.0
                );
            }
        }

        String name = access.getName() != null ? access.getName() : "";
        return new TelemetrySnapshot(
                true,
                new Vec3d(globalPos.x, globalPos.y, globalPos.z),
                velTick,
                angles,
                angVel,
                name
        );
    }
}
