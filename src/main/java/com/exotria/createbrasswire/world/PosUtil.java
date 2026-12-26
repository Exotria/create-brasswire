package com.exotria.createbrasswire.world;

import com.exotria.createbrasswire.core.port.GridPos;
import net.minecraft.core.BlockPos;

/**
 * Zero-overhead conversion utilities between Minecraft {@link BlockPos} and pure-Java {@link GridPos}.
 */
public final class PosUtil {
    private PosUtil() {}

    public static GridPos toGrid(BlockPos pos) {
        return new GridPos(pos.getX(), pos.getY(), pos.getZ());
    }

    public static BlockPos toBlock(GridPos pos) {
        return new BlockPos(pos.x(), pos.y(), pos.z());
    }
}
