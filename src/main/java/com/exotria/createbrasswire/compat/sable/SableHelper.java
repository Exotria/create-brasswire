package com.exotria.createbrasswire.compat.sable;

import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Thin wrapper around {@link SableCompanion} (safe no-op defaults when Sable is not installed).
 */
public final class SableHelper {
    private SableHelper() {}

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
}
