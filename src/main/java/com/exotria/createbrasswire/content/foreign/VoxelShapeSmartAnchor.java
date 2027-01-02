package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor;
import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.Box3d;
import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.SurfaceHit;
import com.exotria.createbrasswire.core.value.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft {@link VoxelShape} bridge for {@link SmartSurfaceAnchor}.
 *
 * <p>Reads a block's live outline {@link VoxelShape}, converts its AABBs into pure-Java
 * {@link Box3d}s, and exposes exact surface snapping and outward normal inference for vanilla,
 * modded, and full-block Create machines while skipping flush 3×3 {@link AbstractWireBlock} panels.
 */
public final class VoxelShapeSmartAnchor {

    private VoxelShapeSmartAnchor() {
    }

    public static List<Box3d> extractBoxes(Level level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return List.of(Box3d.UNIT_CUBE);
        }
        BlockState state = level.getBlockState(pos);
        VoxelShape shape = state.getShape(level, pos);
        if (shape.isEmpty()) {
            return List.of(Box3d.UNIT_CUBE);
        }
        List<AABB> aabbs = shape.toAabbs();
        if (aabbs.isEmpty()) {
            return List.of(Box3d.UNIT_CUBE);
        }
        List<Box3d> out = new ArrayList<>(aabbs.size());
        for (AABB box : aabbs) {
            out.add(new Box3d(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ));
        }
        return out;
    }

    public static SurfaceHit computeHitForBlock(
            Level level,
            BlockPos pos,
            Vec3d targetRelToBlock,
            List<Vec3d> existingAnchors
    ) {
        SurfaceHit override = AnchorOverrideRegistry.resolveForBlock(level, pos, targetRelToBlock, existingAnchors);
        if (override != null) {
            return override;
        }
        return SmartSurfaceAnchor.snapToBoxes(extractBoxes(level, pos), targetRelToBlock, existingAnchors);
    }

    public static Vec3d computeForBlock(
            Level level,
            BlockPos pos,
            Vec3d targetRelToBlock,
            List<Vec3d> existingAnchors
    ) {
        return computeHitForBlock(level, pos, targetRelToBlock, existingAnchors).point();
    }

    @Nullable
    public static Vec3d inferNormalForBlock(Level level, BlockPos pos, @Nullable Vec3d localAnchor) {
        if (localAnchor == null || level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        // Flush 3x3 micro-chips & screens manage their own perimeter/bezel pins without full-block lugs
        if (level.getBlockState(pos).getBlock() instanceof AbstractWireBlock) {
            return null;
        }
        Vec3d overrideNormal = AnchorOverrideRegistry.inferNormalForBlock(level, pos, localAnchor);
        if (overrideNormal != null) {
            return overrideNormal;
        }
        return SmartSurfaceAnchor.inferSurfaceNormal(extractBoxes(level, pos), localAnchor);
    }
}
