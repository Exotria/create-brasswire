package com.exotria.createbrasswire.world;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.graph.WireGraphHost;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.WireNode;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Ephemeral per-{@link ServerLevel} wire graph host (zero global SavedData sprawl).
 *
 * <p>Works seamlessly for both main-world chunks and Sable sublevel plot-grid chunks since both
 * reside inside the {@link ServerLevel} with normal {@link BlockEntity} ticking.
 */
public final class LevelWireGraphHost implements WireGraphHost {

    private static final int SWEEP_INTERVAL_TICKS = 200;
    private static final int SWEEP_SLICE_LIMIT = 64;

    private static final Map<ServerLevel, LevelWireGraphHost> INSTANCES = new WeakHashMap<>();

    private final ServerLevel level;
    private final WireGraphEngine engine;

    private LevelWireGraphHost(ServerLevel level) {
        this.level = level;
        this.engine = new WireGraphEngine(this, BrasswireConfig::snapshotGraphConfig);
    }

    public static LevelWireGraphHost get(ServerLevel level) {
        return INSTANCES.computeIfAbsent(level, LevelWireGraphHost::new);
    }

    public static void clearLevel(ServerLevel level) {
        INSTANCES.remove(level);
    }

    public WireGraphEngine engine() {
        return engine;
    }

    public void tickServer() {
        engine.tick();
        if (level.getGameTime() % SWEEP_INTERVAL_TICKS == 0) {
            engine.sweepStaleEntries(SWEEP_SLICE_LIMIT);
        }
    }

    @Override
    public long getCurrentTick() {
        return level.getGameTime();
    }

    @Override
    public boolean isPositionLoaded(GridPos pos) {
        return level.isLoaded(PosUtil.toBlock(pos));
    }

    @Override
    public WireNode getNode(NodeAddr addr) {
        BlockPos bp = PosUtil.toBlock(addr.pos());
        if (!level.isLoaded(bp)) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(bp);
        if (be instanceof AbstractWireBlockEntity wireBe) {
            return wireBe.getNodeForSlot(addr.slot());
        }
        return addr.slot() == 0 && be instanceof WireNode node ? node : null;
    }

    @Override
    public void markNodeChanged(NodeAddr addr) {
        BlockPos bp = PosUtil.toBlock(addr.pos());
        if (!level.isLoaded(bp)) {
            return;
        }
        BlockEntity be = level.getBlockEntity(bp);
        if (be instanceof AbstractWireBlockEntity wireBe) {
            wireBe.onGraphOutputsUpdated(addr.slot());
        }
    }

    @Override
    public void pruneConnection(NodeAddr receiverAddr, String inputPortId) {
        BlockPos bp = PosUtil.toBlock(receiverAddr.pos());
        if (!level.isLoaded(bp)) {
            return;
        }
        BlockEntity be = level.getBlockEntity(bp);
        if (be instanceof AbstractWireBlockEntity wireBe) {
            wireBe.removeConnectionInternal(receiverAddr.slot(), inputPortId);
        }
    }
}
