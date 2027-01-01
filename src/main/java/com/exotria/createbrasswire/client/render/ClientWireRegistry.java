package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.core.port.ChunkSpatialIndex;
import com.exotria.createbrasswire.core.value.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Lightweight client-side spatial cache of loaded Brasswire nodes partitioned by main-world chunk
 * and Sable plot-grid 16x16x16 section so renderers skip distant bases without frustum pop-out.
 */
public final class ClientWireRegistry {

    private static final WeakHashMap<Level, ChunkSpatialIndex<BlockPos>> LOADED_NODES = new WeakHashMap<>();

    private ClientWireRegistry() {}

    public static synchronized void register(Level level, BlockPos pos) {
        if (level == null || !level.isClientSide || pos == null) {
            return;
        }
        BlockPos imm = pos.immutable();
        boolean inPlot = SableHelper.isInPlotGrid(level, imm);
        LOADED_NODES.computeIfAbsent(level, ignored -> new ChunkSpatialIndex<>())
                .add(imm, imm.getX(), imm.getY(), imm.getZ(), inPlot);
    }

    public static synchronized void unregister(Level level, BlockPos pos) {
        if (level == null || !level.isClientSide || pos == null) {
            return;
        }
        ChunkSpatialIndex<BlockPos> index = LOADED_NODES.get(level);
        if (index != null) {
            index.remove(pos);
        }
    }

    public static synchronized Set<BlockPos> getNodes(Level level) {
        ChunkSpatialIndex<BlockPos> index = LOADED_NODES.get(level);
        return index == null ? Collections.emptySet() : index.snapshotAllSet();
    }

    public static synchronized List<BlockPos> getNodesNearGlobal(Level level, Vec3 globalCenter, double radiusBlocks) {
        if (level == null || globalCenter == null) {
            return List.of();
        }
        ChunkSpatialIndex<BlockPos> index = LOADED_NODES.get(level);
        if (index == null || index.isEmpty()) {
            return List.of();
        }
        return index.queryNearGlobal(
                globalCenter.x,
                globalCenter.y,
                globalCenter.z,
                radiusBlocks,
                plotVec -> {
                    Vec3 g = SableHelper.projectToGlobal(level, new Vec3(plotVec.x(), plotVec.y(), plotVec.z()));
                    return new Vec3d(g.x, g.y, g.z);
                }
        );
    }

    public static synchronized void clear(Level level) {
        LOADED_NODES.remove(level);
    }
}
