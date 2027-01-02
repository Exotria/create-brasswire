package com.exotria.createbrasswire.api;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.core.graph.WireGraphConfig;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireLinkMode;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

/**
 * Public, stable inter-mod API for Create: Brasswire.
 *
 * <p>Block-moving mods (such as Cutaway, pistons, or spatial contraption movers) can invoke
 * {@link #notifyNodeMoved(Level, BlockPos, BlockPos)} or {@link #notifyNodesMoved(Level, Map)}
 * immediately after relocating one or more blocks so Brasswire shifts relative wire offsets and
 * reverse-index subscriptions cleanly without requiring a global UUID registry.
 */
public final class BrasswireAPI {

    private BrasswireAPI() {}

    /**
     * Notifies Create: Brasswire that a single block (and any 3x3 chip slots it hosts) moved from
     * {@code oldPos} to {@code newPos} within {@code level}.
     *
     * <p>Shifts outgoing relative offsets on the moved block and updates every loaded downstream
     * subscriber pointing at {@code oldPos}. Any wire stretched beyond the configured physical
     * span limit stays attached as red &amp; inactive (never auto-snapped) until moved back into
     * range. Safe no-op on client levels or when {@code oldPos.equals(newPos)}.
     *
     * @return number of wire connections updated
     */
    public static int notifyNodeMoved(Level level, BlockPos oldPos, BlockPos newPos) {
        if (!(level instanceof ServerLevel serverLevel) || oldPos == null || newPos == null || oldPos.equals(newPos)) {
            return 0;
        }
        return LevelWireGraphHost.get(serverLevel).notifyBlocksMoved(
                Map.of(PosUtil.toGrid(oldPos), PosUtil.toGrid(newPos))
        );
    }

    /**
     * Atomic batch overload of {@link #notifyNodeMoved(Level, BlockPos, BlockPos)} for moving
     * multi-block structures together. Co-moved wire endpoints preserve their relative offsets
     * cleanly, while wires bridging moved and stationary blocks shift to stay attached.
     *
     * @param movedPositions map of {@code oldPos -> newPos} for every moved block in the batch
     * @return number of wire connections updated
     */
    public static int notifyNodesMoved(Level level, Map<BlockPos, BlockPos> movedPositions) {
        if (!(level instanceof ServerLevel serverLevel) || movedPositions == null || movedPositions.isEmpty()) {
            return 0;
        }
        Map<GridPos, GridPos> gridMoves = new HashMap<>(movedPositions.size());
        for (Map.Entry<BlockPos, BlockPos> e : movedPositions.entrySet()) {
            if (e.getKey() != null && e.getValue() != null && !e.getKey().equals(e.getValue())) {
                gridMoves.put(PosUtil.toGrid(e.getKey()), PosUtil.toGrid(e.getValue()));
            }
        }
        if (gridMoves.isEmpty()) {
            return 0;
        }
        return LevelWireGraphHost.get(serverLevel).notifyBlocksMoved(gridMoves);
    }

    /**
     * Checks whether a local wire connection at {@code receiverPos} is currently over-stretched
     * beyond the server's configured {@code maxLocalWireLength} (red &amp; inactive state).
     */
    public static boolean isWireOverstretched(Level level, BlockPos receiverPos, WireConnection connection) {
        if (receiverPos == null || connection == null || connection.linkMode() != WireLinkMode.LOCAL_RELATIVE) {
            return false;
        }
        double maxSpan = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.maxLocalWireLength.get()
                : WireGraphConfig.DEFAULT_MAX_LOCAL_WIRE_LENGTH;
        return connection.isOverstretched(PosUtil.toGrid(receiverPos), maxSpan);
    }

    /**
     * Notifies the Brasswire wire graph that an external capability-based {@link IWireNode} at
     * {@code pos} updated one or more of its outputs so downstream subscribers re-evaluate immediately.
     */
    public static void pushOutput(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl) || pos == null) {
            return;
        }
        LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(
                com.exotria.createbrasswire.core.port.NodeAddr.of(PosUtil.toGrid(pos), 0)
        );
    }

    /**
     * Registers a pluggable read-only storage backend (e.g., AE2, Refined Storage 2) used by
     * {@code Network Stock Link} blocks. Higher-priority backends are probed first.
     */
    public static void registerStockBackend(IStockNetworkBackend backend) {
        StockBackendRegistry.register(backend);
    }
}
