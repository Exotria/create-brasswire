package com.exotria.createbrasswire.content.screen;

import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout.PanelCell;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout.PlaneBasis;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout.SolvedTile;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * Event-driven cluster solver bridging Minecraft {@link ServerLevel} block entities with the
 * pure-Java {@link ScreenSpanLayout} solver.
 *
 * <p>Never force-loads unloaded chunks: every BFS step guards with {@code level.isLoaded(...)}.
 * Runs strictly on placement, break, wire edit, subscription change, or config change — zero idle
 * server ticking.
 */
public final class ScreenSpanManager {

    private static final ThreadLocal<Boolean> RECOMPUTING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final int[][] CARDINAL_2D = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
    };

    private ScreenSpanManager() {
    }

    public static void recomputeCluster(ServerLevel level, BlockPos seedPos) {
        if (level == null || seedPos == null || Boolean.TRUE.equals(RECOMPUTING.get())) {
            return;
        }
        if (!level.isLoaded(seedPos)) {
            return;
        }
        if (!(level.getBlockEntity(seedPos) instanceof ISpannableScreen seed)) {
            return;
        }
        BlockState seedState = seed.getSpanBlockState();
        if (!hasOrientationProps(seedState)) {
            return;
        }

        RECOMPUTING.set(Boolean.TRUE);
        try {
            AttachFace attachFace = seedState.getValue(AbstractWireBlock.FACE);
            net.minecraft.core.Direction facing = seedState.getValue(AbstractWireBlock.FACING);
            BentoCanvasLayout.PlacementDepth depth = seed.getSpanDepth();
            PlaneBasis basis = PlaneBasis.forOrientation(
                    WireTouchscreenBlock.toMountFace(attachFace),
                    WireTouchscreenBlock.toMountFacing(facing)
            );

            Map<Long, ISpannableScreen> nodesByKey = new HashMap<>();
            Map<Long, int[]> coordsByKey = new HashMap<>();
            List<PanelCell> cells = new ArrayList<>();
            Queue<int[]> queue = new ArrayDeque<>();
            Set<Long> visited = new HashSet<>();

            long seedKey = ScreenSpanLayout.packKey(0, 0);
            visited.add(seedKey);
            queue.add(new int[]{0, 0});

            while (!queue.isEmpty() && nodesByKey.size() < ScreenSpanLayout.MAX_CLUSTER_TILES) {
                int[] cur = queue.poll();
                int col = cur[0];
                int row = cur[1];
                int[] d = basis.offsetBlocks(col, row);
                BlockPos pos = seedPos.offset(d[0], d[1], d[2]);
                if (!level.isLoaded(pos)) {
                    continue;
                }
                if (!(level.getBlockEntity(pos) instanceof ISpannableScreen panel)) {
                    continue;
                }
                BlockState st = panel.getSpanBlockState();
                if (!hasOrientationProps(st)
                        || st.getValue(AbstractWireBlock.FACE) != attachFace
                        || st.getValue(AbstractWireBlock.FACING) != facing
                        || panel.getSpanDepth() != depth) {
                    continue;
                }

                long key = ScreenSpanLayout.packKey(col, row);
                nodesByKey.put(key, panel);
                coordsByKey.put(key, new int[]{col, row});
                cells.add(new PanelCell(
                        col,
                        row,
                        panel.isTouchscreenPanel(),
                        panel.isWiredForSpanning(),
                        panel.isUserConfiguredForSpanning(),
                        panel.isAutoSpanEnabled(),
                        panel.getMaxSpanWidth(),
                        panel.getMaxSpanHeight()
                ));

                for (int[] dir : CARDINAL_2D) {
                    int nc = col + dir[0];
                    int nr = row + dir[1];
                    long nk = ScreenSpanLayout.packKey(nc, nr);
                    if (visited.add(nk)) {
                        queue.add(new int[]{nc, nr});
                    }
                }
            }

            Map<Long, SolvedTile> solved = ScreenSpanLayout.solve(
                    cells,
                    ScreenSpanLayout.MAX_SPAN_WIDTH,
                    ScreenSpanLayout.MAX_SPAN_HEIGHT
            );

            for (Map.Entry<Long, ISpannableScreen> entry : nodesByKey.entrySet()) {
                long key = entry.getKey();
                ISpannableScreen panel = entry.getValue();
                SolvedTile tile = solved.get(key);
                if (tile == null) {
                    panel.applySpanState(false, 1, 1, 0, 0, BlockPos.ZERO);
                    continue;
                }
                BlockPos masterOffset = BlockPos.ZERO;
                if (tile.slave()) {
                    int[] md = basis.offsetBlocks(tile.masterCol() - tile.col(), tile.masterRow() - tile.row());
                    masterOffset = new BlockPos(md[0], md[1], md[2]);
                }
                panel.applySpanState(
                        tile.slave(),
                        tile.spanWidth(),
                        tile.spanHeight(),
                        tile.tileCol(),
                        tile.tileRow(),
                        masterOffset
                );
            }
        } finally {
            RECOMPUTING.set(Boolean.FALSE);
        }
    }

    public static void recomputeNeighbors(ServerLevel level, BlockPos removedPos, BlockState removedState) {
        if (level == null || removedPos == null || !hasOrientationProps(removedState)) {
            return;
        }
        PlaneBasis basis = PlaneBasis.forOrientation(
                WireTouchscreenBlock.toMountFace(removedState.getValue(AbstractWireBlock.FACE)),
                WireTouchscreenBlock.toMountFacing(removedState.getValue(AbstractWireBlock.FACING))
        );
        for (int[] dir : CARDINAL_2D) {
            int[] d = basis.offsetBlocks(dir[0], dir[1]);
            BlockPos neighborPos = removedPos.offset(d[0], d[1], d[2]);
            if (level.isLoaded(neighborPos) && level.getBlockEntity(neighborPos) instanceof ISpannableScreen) {
                recomputeCluster(level, neighborPos);
            }
        }
    }

    /**
     * Schedules a deferred cluster recompute for loaded coplanar neighbors in adjacent chunks
     * when a panel unloads across a chunk border (never force-loads chunks).
     */
    public static void scheduleChunkUnloadNeighborSplit(ServerLevel level, BlockPos unloadingPos, BlockState unloadingState) {
        if (level == null || unloadingPos == null || !hasOrientationProps(unloadingState)) {
            return;
        }
        PlaneBasis basis = PlaneBasis.forOrientation(
                WireTouchscreenBlock.toMountFace(unloadingState.getValue(AbstractWireBlock.FACE)),
                WireTouchscreenBlock.toMountFacing(unloadingState.getValue(AbstractWireBlock.FACING))
        );
        int selfCx = unloadingPos.getX() >> 4;
        int selfCz = unloadingPos.getZ() >> 4;
        for (int[] dir : CARDINAL_2D) {
            int[] d = basis.offsetBlocks(dir[0], dir[1]);
            BlockPos neighborPos = unloadingPos.offset(d[0], d[1], d[2]);
            if (((neighborPos.getX() >> 4) != selfCx || (neighborPos.getZ() >> 4) != selfCz)
                    && level.isLoaded(neighborPos)) {
                com.exotria.createbrasswire.world.LevelWireGraphHost.get(level)
                        .scheduleDeferredSpanRecompute(neighborPos);
            }
        }
    }

    public static BlockPos resolveMasterPos(BlockPos pos, boolean slave, BlockPos masterOffset) {
        if (!slave || masterOffset == null || masterOffset.equals(BlockPos.ZERO)) {
            return pos;
        }
        return pos.offset(masterOffset);
    }

    /**
     * Computes the world-space axis-aligned bounding box spanning all tiles owned by the master
     * at {@code masterPos}, preventing frustum-culling pop-out when the origin tile leaves view.
     */
    public static AABB computeSpanBoundsAabb(
            BlockPos masterPos,
            BlockState state,
            int spanWidth,
            int spanHeight,
            int masterTileCol,
            int masterTileRow
    ) {
        if (masterPos == null) {
            return new AABB(BlockPos.ZERO);
        }
        int safeW = Math.max(1, spanWidth);
        int safeH = Math.max(1, spanHeight);
        if ((safeW <= 1 && safeH <= 1) || !hasOrientationProps(state)) {
            return new AABB(masterPos);
        }
        PlaneBasis basis = PlaneBasis.forOrientation(
                WireTouchscreenBlock.toMountFace(state.getValue(AbstractWireBlock.FACE)),
                WireTouchscreenBlock.toMountFacing(state.getValue(AbstractWireBlock.FACING))
        );
        int[] d0 = basis.offsetBlocks(-masterTileCol, -masterTileRow);
        int[] d1 = basis.offsetBlocks((safeW - 1) - masterTileCol, (safeH - 1) - masterTileRow);
        BlockPos p0 = masterPos.offset(d0[0], d0[1], d0[2]);
        BlockPos p1 = masterPos.offset(d1[0], d1[1], d1[2]);
        return new AABB(
                Math.min(p0.getX(), p1.getX()),
                Math.min(p0.getY(), p1.getY()),
                Math.min(p0.getZ(), p1.getZ()),
                Math.max(p0.getX(), p1.getX()) + 1.0,
                Math.max(p0.getY(), p1.getY()) + 1.0,
                Math.max(p0.getZ(), p1.getZ()) + 1.0
        );
    }

    public static void writeSpanNbt(
            CompoundTag parent,
            boolean slave,
            int width,
            int height,
            int tileCol,
            int tileRow,
            BlockPos masterOffset
    ) {
        if (!slave && width <= 1 && height <= 1) {
            return; // Keep solo 1x1 panels NBT-identical with legacy saves
        }
        CompoundTag st = new CompoundTag();
        st.putBoolean("Slave", slave);
        st.putInt("W", Math.max(1, width));
        st.putInt("H", Math.max(1, height));
        st.putInt("TC", Math.max(0, tileCol));
        st.putInt("TR", Math.max(0, tileRow));
        if (slave && masterOffset != null && !masterOffset.equals(BlockPos.ZERO)) {
            st.putInt("MX", masterOffset.getX());
            st.putInt("MY", masterOffset.getY());
            st.putInt("MZ", masterOffset.getZ());
        }
        parent.put("Span", st);
    }

    public record LoadedSpanState(
            boolean slave,
            int width,
            int height,
            int tileCol,
            int tileRow,
            BlockPos masterOffset
    ) {
        public static final LoadedSpanState SOLO = new LoadedSpanState(false, 1, 1, 0, 0, BlockPos.ZERO);
    }

    public static LoadedSpanState readSpanNbt(CompoundTag parent) {
        if (parent == null || !parent.contains("Span", CompoundTag.TAG_COMPOUND)) {
            return LoadedSpanState.SOLO;
        }
        CompoundTag st = parent.getCompound("Span");
        boolean slave = st.getBoolean("Slave");
        int w = BentoCanvasLayout.clampInt(st.contains("W") ? st.getInt("W") : 1, 1, ScreenSpanLayout.MAX_SPAN_WIDTH);
        int h = BentoCanvasLayout.clampInt(st.contains("H") ? st.getInt("H") : 1, 1, ScreenSpanLayout.MAX_SPAN_HEIGHT);
        int tc = BentoCanvasLayout.clampInt(st.getInt("TC"), 0, w - 1);
        int tr = BentoCanvasLayout.clampInt(st.getInt("TR"), 0, h - 1);
        BlockPos offset = slave
                ? new BlockPos(st.getInt("MX"), st.getInt("MY"), st.getInt("MZ"))
                : BlockPos.ZERO;
        return new LoadedSpanState(slave, w, h, tc, tr, offset);
    }

    public static boolean hasOrientationProps(BlockState state) {
        return state != null
                && state.hasProperty(AbstractWireBlock.FACE)
                && state.hasProperty(AbstractWireBlock.FACING);
    }
}
