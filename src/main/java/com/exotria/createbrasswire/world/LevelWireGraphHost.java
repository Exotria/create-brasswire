package com.exotria.createbrasswire.world;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.graph.ForeignPollTracker;
import com.exotria.createbrasswire.core.graph.StaggeredPollScheduler;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.graph.WireGraphHost;
import com.exotria.createbrasswire.core.logistics.NetworkSnapshotCache;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.WireNode;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Ephemeral per-{@link ServerLevel} wire graph host (zero global SavedData sprawl).
 *
 * <p>Works seamlessly for both main-world chunks and Sable sublevel plot-grid chunks since both
 * reside inside the {@link ServerLevel} with normal {@link BlockEntity} lifecycle hooks. Owns
 * event-driven active wake-ups, phase-staggered polling, shared 1-snapshot/sec storage network
 * caching, and deferred burst-flushes so idle Brasswire blocks sleep at zero server tick cost.
 */
public final class LevelWireGraphHost implements WireGraphHost {

    private static final int SWEEP_INTERVAL_TICKS = 200;
    private static final int SWEEP_SLICE_LIMIT = 64;
    private static final int STORAGE_SNAPSHOT_TTL_TICKS = 20; // 1 snapshot/sec per network

    private static final Map<ServerLevel, LevelWireGraphHost> INSTANCES = new WeakHashMap<>();

    private final ServerLevel level;
    private final WireGraphEngine engine;
    private final StaggeredPollScheduler pollScheduler = new StaggeredPollScheduler();
    private final ForeignPollTracker foreignPollTracker = new ForeignPollTracker();
    private final ForeignPollTracker.ForeignNodeAccess foreignNodeAccess = new ForeignPollTracker.ForeignNodeAccess() {
        @Override
        public boolean isPositionLoaded(GridPos pos) {
            return level.isLoaded(PosUtil.toBlock(pos));
        }

        @Override
        public boolean isNativeEventDrivenNode(GridPos pos) {
            BlockPos bp = PosUtil.toBlock(pos);
            return level.isLoaded(bp) && level.getBlockEntity(bp) instanceof AbstractWireBlockEntity;
        }

        @Override
        public int getPassivePollIntervalTicks(GridPos pos) {
            BlockPos bp = PosUtil.toBlock(pos);
            IWireNode cap = BrasswireCapabilities.resolveAnySide(level, bp, null);
            return (cap != null && !(cap instanceof AbstractWireBlockEntity)) ? cap.passivePollIntervalTicks() : 0;
        }

        @Override
        public WireNode getForeignNode(NodeAddr addr) {
            IWireNode cap = BrasswireCapabilities.resolveAnySide(level, PosUtil.toBlock(addr.pos()), null);
            return cap != null ? cap.getNodeForSlot(addr.slot()) : null;
        }

        @Override
        public void onForeignOutputsChanged(NodeAddr addr) {
            engine.notifyOutputsChanged(addr);
        }
    };
    private final NetworkSnapshotCache<Object, Object> storageSnapshots =
            new NetworkSnapshotCache<>(STORAGE_SNAPSHOT_TTL_TICKS);
    private final Set<BlockPos> deferredScreenSyncs = new LinkedHashSet<>();
    private final Set<BlockPos> deferredVisualSyncs = new LinkedHashSet<>();
    private final Set<BlockPos> deferredSpanRecomputes = new LinkedHashSet<>();

    private LevelWireGraphHost(ServerLevel level) {
        this.level = level;
        this.engine = new WireGraphEngine(this, BrasswireConfig::snapshotGraphConfig);
    }

    public static LevelWireGraphHost get(ServerLevel level) {
        return INSTANCES.computeIfAbsent(level, LevelWireGraphHost::new);
    }

    @Nullable
    public static LevelWireGraphHost getIfPresent(ServerLevel level) {
        return INSTANCES.get(level);
    }

    public static void clearLevel(ServerLevel level) {
        INSTANCES.remove(level);
    }

    public WireGraphEngine engine() {
        return engine;
    }

    public StaggeredPollScheduler pollScheduler() {
        return pollScheduler;
    }

    public ForeignPollTracker foreignPollTracker() {
        return foreignPollTracker;
    }

    /** Wakes any subscribed passive foreign nodes waiting inside a newly loaded chunk. */
    public void onChunkLoaded(int chunkX, int chunkZ) {
        foreignPollTracker.onChunkLoaded(GridPos.packChunkKey(chunkX, chunkZ), foreignNodeAccess);
    }

    @SuppressWarnings("unchecked")
    public <T> T getCachedStorageSnapshot(UUID networkId, Supplier<T> loader) {
        return getCachedStorageSnapshot((Object) networkId, loader);
    }

    public void invalidateStorageSnapshot(UUID networkId) {
        invalidateStorageSnapshot((Object) networkId);
    }

    @SuppressWarnings("unchecked")
    public <T> T getCachedStorageSnapshot(Object networkKey, Supplier<T> loader) {
        return (T) storageSnapshots.getOrCompute(networkKey, level.getGameTime(), loader::get);
    }

    public void invalidateStorageSnapshot(Object networkKey) {
        storageSnapshots.invalidate(networkKey);
    }

    public void requestActiveTick(BlockPos pos) {
        if (pos != null) {
            pollScheduler.requestActiveTick(PosUtil.toGrid(pos));
        }
    }

    public void cancelActiveTick(BlockPos pos) {
        if (pos != null) {
            pollScheduler.cancelActiveTick(PosUtil.toGrid(pos));
        }
    }

    public void registerPoll(BlockPos pos, int intervalTicks) {
        if (pos != null) {
            pollScheduler.registerPoll(PosUtil.toGrid(pos), intervalTicks);
        }
    }

    public void unregisterPoll(BlockPos pos) {
        if (pos != null) {
            pollScheduler.unregisterPoll(PosUtil.toGrid(pos));
        }
    }

    public void scheduleDeferredScreenSync(BlockPos pos) {
        if (pos != null) {
            deferredScreenSyncs.add(pos.immutable());
        }
    }

    public void scheduleDeferredVisualSync(BlockPos pos) {
        if (pos != null) {
            deferredVisualSyncs.add(pos.immutable());
        }
    }

    public void scheduleDeferredSpanRecompute(BlockPos pos) {
        if (pos != null) {
            deferredSpanRecomputes.add(pos.immutable());
        }
    }

    public int getPendingScreenSyncCount() {
        return deferredScreenSyncs.size();
    }

    public void tickServer() {
        long now = level.getGameTime();
        // Run active wake-ups and due staggered polls BEFORE engine.tick() so any newly emitted
        // outputs propagate on the exact same server tick with zero extra 1-tick delay.
        runScheduledActiveTicks();
        runDuePolls(now);
        foreignPollTracker.tick(now, foreignNodeAccess);
        engine.tick();
        flushDeferredScreenSyncs();
        flushDeferredVisualSyncs();
        flushDeferredSpanRecomputes();
        if (now % SWEEP_INTERVAL_TICKS == 0) {
            engine.sweepStaleEntries(SWEEP_SLICE_LIMIT);
            storageSnapshots.evictExpired(now);
        }
    }

    private void runScheduledActiveTicks() {
        pollScheduler.drainActiveTicks(gridPos -> {
            BlockPos bp = PosUtil.toBlock(gridPos);
            if (!level.isLoaded(bp)) {
                return false;
            }
            if (level.getBlockEntity(bp) instanceof AbstractWireBlockEntity wireBe && !wireBe.isRemoved()) {
                return wireBe.onScheduledActiveTick();
            }
            return false;
        });
    }

    private void runDuePolls(long now) {
        pollScheduler.collectDuePolls(now, gridPos -> {
            BlockPos bp = PosUtil.toBlock(gridPos);
            if (!level.isLoaded(bp)) {
                pollScheduler.unregisterPoll(gridPos);
                return;
            }
            if (level.getBlockEntity(bp) instanceof AbstractWireBlockEntity wireBe && !wireBe.isRemoved()) {
                wireBe.onScheduledPoll(now);
            } else {
                pollScheduler.unregisterPoll(gridPos);
            }
        });
    }

    private void flushDeferredScreenSyncs() {
        if (deferredScreenSyncs.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        Iterator<BlockPos> it = deferredScreenSyncs.iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            if (!level.isLoaded(pos)) {
                it.remove();
                continue;
            }
            if (level.getBlockEntity(pos) instanceof WireScreenBlockEntity screenBe) {
                if (screenBe.tryFlushDeferredSync(now)) {
                    it.remove();
                }
            } else {
                it.remove();
            }
        }
    }

    private void flushDeferredVisualSyncs() {
        if (deferredVisualSyncs.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        Iterator<BlockPos> it = deferredVisualSyncs.iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            if (!level.isLoaded(pos)) {
                it.remove();
                continue;
            }
            if (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity wireBe) {
                if (wireBe.tryFlushDeferredVisualSync(now)) {
                    it.remove();
                }
            } else {
                it.remove();
            }
        }
    }

    private void flushDeferredSpanRecomputes() {
        if (deferredSpanRecomputes.isEmpty()) {
            return;
        }
        Iterator<BlockPos> it = deferredSpanRecomputes.iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            it.remove();
            if (level.isLoaded(pos)
                    && level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.screen.ISpannableScreen) {
                com.exotria.createbrasswire.content.screen.ScreenSpanManager.recomputeCluster(level, pos);
            }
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
    public void onSourceSubscriptionChanged(NodeAddr sourceAddr, boolean hasSubscribers) {
        foreignPollTracker.onSourceSubscriptionChanged(sourceAddr, hasSubscribers, foreignNodeAccess);
        if (sourceAddr.slot() == 0) {
            BlockPos bp = PosUtil.toBlock(sourceAddr.pos());
            if (level.isLoaded(bp)
                    && level.getBlockEntity(bp) instanceof com.exotria.createbrasswire.content.screen.ISpannableScreen) {
                com.exotria.createbrasswire.content.screen.ScreenSpanManager.recomputeCluster(level, bp);
            }
        }
    }

    @Override
    public WireNode getNode(NodeAddr addr) {
        BlockPos bp = PosUtil.toBlock(addr.pos());
        if (!level.isLoaded(bp)) {
            return null;
        }
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(bp);
        if (!st.isAir()) {
            String ns = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace();
            if (com.exotria.createbrasswire.core.compat.CompatQuarantine.isDisabledOrQuarantined(ns)) {
                return com.exotria.createbrasswire.content.foreign.DormantCompatWireNode.of(ns);
            }
        }
        IWireNode cap = BrasswireCapabilities.resolveAnySide(level, bp, null);
        if (cap != null) {
            return cap.getNodeForSlot(addr.slot());
        }
        BlockEntity be = level.getBlockEntity(bp);
        return addr.slot() == 0 && be instanceof WireNode node ? node : null;
    }

    @Override
    public void markNodeChanged(NodeAddr addr) {
        BlockPos bp = PosUtil.toBlock(addr.pos());
        if (!level.isLoaded(bp)) {
            return;
        }
        IWireNode cap = BrasswireCapabilities.resolveAnySide(level, bp, null);
        if (cap != null) {
            cap.onGraphOutputsUpdated(addr.slot());
        }
    }

    @Override
    public void pruneConnection(NodeAddr receiverAddr, String inputPortId) {
        BlockPos bp = PosUtil.toBlock(receiverAddr.pos());
        if (!level.isLoaded(bp)) {
            return;
        }
        IWireNode cap = BrasswireCapabilities.resolveAnySide(level, bp, null);
        if (cap != null) {
            cap.removeConnectionInternal(receiverAddr.slot(), inputPortId);
        }
    }

    @Override
    public void updateConnection(NodeAddr receiverAddr, String inputPortId, com.exotria.createbrasswire.core.port.WireConnection updated) {
        BlockPos bp = PosUtil.toBlock(receiverAddr.pos());
        if (!level.isLoaded(bp)) {
            return;
        }
        IWireNode cap = BrasswireCapabilities.resolveAnySide(level, bp, null);
        if (cap != null) {
            cap.setConnection(receiverAddr.slot(), inputPortId, updated);
        }
    }

    @Override
    public int getSlotCount(GridPos pos) {
        BlockPos bp = PosUtil.toBlock(pos);
        if (!level.isLoaded(bp)) {
            return 1;
        }
        IWireNode cap = BrasswireCapabilities.resolveAnySide(level, bp, null);
        return cap != null ? cap.getSlotCount() : 1;
    }

    /**
     * Handles external block movement (e.g. Cutaway / block-moving mods), shifting relative wire
     * offsets, loaded reverse-index subscribers, and any pending scheduled sync/poll entries.
     */
    public int notifyBlocksMoved(Map<GridPos, GridPos> movedPositions) {
        if (movedPositions == null || movedPositions.isEmpty()) {
            return 0;
        }
        for (Map.Entry<GridPos, GridPos> e : movedPositions.entrySet()) {
            GridPos oldGrid = e.getKey();
            GridPos newGrid = e.getValue();
            if (oldGrid != null && newGrid != null && !oldGrid.equals(newGrid)) {
                pollScheduler.cancelActiveTick(oldGrid);
                pollScheduler.unregisterPoll(oldGrid);
                BlockPos oldBp = PosUtil.toBlock(oldGrid);
                BlockPos newBp = PosUtil.toBlock(newGrid);
                if (deferredScreenSyncs.remove(oldBp)) {
                    deferredScreenSyncs.add(newBp.immutable());
                }
                if (deferredVisualSyncs.remove(oldBp)) {
                    deferredVisualSyncs.add(newBp.immutable());
                }
            }
        }
        return engine.notifyBlocksMoved(movedPositions);
    }
}
