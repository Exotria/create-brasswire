package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout.LayoutEdge;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout.LayoutNode;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout.LayoutResult;
import com.exotria.createbrasswire.core.tool.TraceFlowchartLayout.RawEdge;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server-side manager for temporary, zero-idle-cost Live Network Flowchart ({@code Trace / Inspect})
 * sessions.
 *
 * <p>Builds a bounded bidirectional BFS subgraph ({@code <= 3} hops each direction, {@code <= 28}
 * nodes) once on open/re-center, transmits one {@link TraceTopologyPayload}, and then streams
 * throttled ({@code 5 Hz}) {@link TraceDeltaPayload} packets containing ONLY changed live values
 * until the player closes the screen, logs out, changes dimension, or walks out of range.
 */
public final class TraceSessionManager {

    private static final int PUSH_INTERVAL_TICKS = 4; // 5 Hz
    private static final double MIN_TRACK_RANGE = 40.0;
    private static final AtomicInteger REVISION_COUNTER = new AtomicInteger(1);

    private static final class Session {
        final int revision;
        final ResourceKey<Level> dimension;
        final BlockPos centerPos;
        final LayoutResult layout;
        final String[] lastNodeValues;
        final int[] lastNodeMasks;
        final int[] lastNodeHz;
        final int[] changeWindowCounts;
        final String[] lastEdgeValues;
        final com.exotria.createbrasswire.core.tool.PulseCatcher pulseCatcher = new com.exotria.createbrasswire.core.tool.PulseCatcher();
        int windowTicksElapsed = 0;

        Session(int revision, ResourceKey<Level> dimension, BlockPos centerPos, LayoutResult layout) {
            this.revision = revision;
            this.dimension = dimension;
            this.centerPos = centerPos;
            this.layout = layout;
            int n = layout.nodes().size();
            int e = layout.edges().size();
            this.lastNodeValues = new String[n];
            this.lastNodeMasks = new int[n];
            this.lastNodeHz = new int[n];
            this.changeWindowCounts = new int[n];
            this.lastEdgeValues = new String[e];
        }
    }

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    private TraceSessionManager() {}

    public static void subscribe(ServerPlayer player, BlockPos centerPos, int centerSlot) {
        ServerLevel level = player.serverLevel();
        double maxRange = Math.max(MIN_TRACK_RANGE, getReach(player) * 4.0);
        if (SableHelper.distanceSquared(level, player.getEyePosition(), Vec3.atCenterOf(centerPos)) > maxRange * maxRange) {
            SESSIONS.remove(player.getUUID());
            return;
        }
        if (!level.isLoaded(centerPos) || BrasswireCapabilities.resolveAnySide(level, centerPos, null) == null) {
            SESSIONS.remove(player.getUUID());
            return;
        }

        LevelWireGraphHost host = LevelWireGraphHost.get(level);
        WireGraphEngine engine = host.engine();
        NodeAddr centerAddr = NodeAddr.of(PosUtil.toGrid(centerPos), Math.max(0, centerSlot));

        LayoutResult layout = TraceFlowchartLayout.build(
                centerAddr,
                addr -> collectUpstream(level, host, addr),
                addr -> collectDownstream(level, host, engine, addr),
                TraceFlowchartLayout.DEFAULT_MAX_HOPS_UP,
                TraceFlowchartLayout.DEFAULT_MAX_HOPS_DOWN,
                TraceFlowchartLayout.DEFAULT_MAX_NODES
        );

        int rev = REVISION_COUNTER.incrementAndGet();
        Session session = new Session(rev, level.dimension(), centerPos.immutable(), layout);
        long tick = level.getGameTime();

        List<TraceTopologyPayload.TraceNodeInfo> nodeInfos = new ArrayList<>(layout.nodes().size());
        GridPos centerGrid = centerAddr.pos();
        for (int i = 0; i < layout.nodes().size(); i++) {
            LayoutNode ln = layout.nodes().get(i);
            BlockPos pos = PosUtil.toBlock(ln.addr().pos());
            String label = resolveSmartLabel(level, pos, ln.addr().slot(), centerGrid);
            String subtitle = resolveSubtitle(level, pos, ln.addr().slot(), centerGrid);
            String val = samplePrimaryValue(level, pos, ln.addr().slot());
            session.pulseCatcher.sampleText("n:" + i, val, tick);
            int mask = sampleStatusMask(level, host, ln.addr());
            session.lastNodeValues[i] = val;
            session.lastNodeMasks[i] = mask;
            session.lastNodeHz[i] = 0;

            nodeInfos.add(new TraceTopologyPayload.TraceNodeInfo(
                    ln.index(),
                    pos,
                    ln.addr().slot(),
                    ln.column(),
                    ln.row(),
                    label,
                    subtitle,
                    val,
                    mask,
                    0,
                    ln.truncatedUp(),
                    ln.truncatedDown()
            ));
        }

        List<TraceTopologyPayload.TraceEdgeInfo> edgeInfos = new ArrayList<>(layout.edges().size());
        for (int i = 0; i < layout.edges().size(); i++) {
            LayoutEdge le = layout.edges().get(i);
            String val = sampleEdgeValue(level, layout, le);
            session.pulseCatcher.sampleText("e:" + i, val, tick);
            session.lastEdgeValues[i] = val;
            edgeInfos.add(new TraceTopologyPayload.TraceEdgeInfo(
                    le.edgeId(),
                    le.sourceIndex(),
                    le.sourcePort(),
                    le.targetIndex(),
                    le.targetPort(),
                    le.colorRgb(),
                    le.backEdge(),
                    val
            ));
        }

        SESSIONS.put(player.getUUID(), session);
        PacketDistributor.sendToPlayer(player, new TraceTopologyPayload(
                rev,
                layout.centerIndex(),
                layout.minColumn(),
                layout.maxColumn(),
                nodeInfos,
                edgeInfos
        ));
    }

    public static void unsubscribe(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    public static void onPlayerLoggedOut(UUID playerId) {
        SESSIONS.remove(playerId);
    }

    public static void tickServer(MinecraftServer server) {
        if (SESSIONS.isEmpty()) {
            return;
        }
        boolean pushNow = server.getTickCount() % PUSH_INTERVAL_TICKS == 0;
        Iterator<Map.Entry<UUID, Session>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Session> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.isRemoved()) {
                it.remove();
                continue;
            }
            if (!tickSession(player, entry.getValue(), pushNow)) {
                it.remove();
            }
        }
    }

    private static boolean tickSession(ServerPlayer player, Session session, boolean pushNow) {
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(session.dimension)) {
            return false;
        }
        double maxRange = Math.max(MIN_TRACK_RANGE, getReach(player) * 4.5);
        if (SableHelper.distanceSquared(level, player.getEyePosition(), Vec3.atCenterOf(session.centerPos)) > maxRange * maxRange) {
            return false;
        }
        if (!level.isLoaded(session.centerPos)) {
            return false;
        }

        LayoutResult layout = session.layout;
        long tick = level.getGameTime();
        // Sample PulseCatcher every tick for active trace sessions so 1-tick pulses stretch cleanly
        for (int i = 0; i < layout.nodes().size(); i++) {
            LayoutNode ln = layout.nodes().get(i);
            BlockPos pos = PosUtil.toBlock(ln.addr().pos());
            session.pulseCatcher.sampleText("n:" + i, samplePrimaryValue(level, pos, ln.addr().slot()), tick);
        }
        for (int i = 0; i < layout.edges().size(); i++) {
            session.pulseCatcher.sampleText("e:" + i, sampleEdgeValue(level, layout, layout.edges().get(i)), tick);
        }
        if (!pushNow) {
            return true;
        }

        LevelWireGraphHost host = LevelWireGraphHost.get(level);

        session.windowTicksElapsed += PUSH_INTERVAL_TICKS;
        boolean rolloverSec = session.windowTicksElapsed >= 20;

        List<TraceDeltaPayload.NodeDelta> nodeDeltas = new ArrayList<>();
        for (int i = 0; i < layout.nodes().size(); i++) {
            LayoutNode ln = layout.nodes().get(i);
            BlockPos pos = PosUtil.toBlock(ln.addr().pos());
            String rawVal = samplePrimaryValue(level, pos, ln.addr().slot());
            String val = session.pulseCatcher.formatTextWithPulse("n:" + i, rawVal, tick);
            int mask = sampleStatusMask(level, host, ln.addr());
            boolean valChanged = !Objects.equals(session.lastNodeValues[i], val);
            if (valChanged) {
                session.changeWindowCounts[i]++;
            }
            int hz = session.lastNodeHz[i];
            if (rolloverSec) {
                hz = session.changeWindowCounts[i];
                session.changeWindowCounts[i] = 0;
            }
            if (valChanged || mask != session.lastNodeMasks[i] || hz != session.lastNodeHz[i]) {
                session.lastNodeValues[i] = val;
                session.lastNodeMasks[i] = mask;
                session.lastNodeHz[i] = hz;
                nodeDeltas.add(new TraceDeltaPayload.NodeDelta(i, val, mask, hz));
            }
        }
        if (rolloverSec) {
            session.windowTicksElapsed = 0;
        }

        List<TraceDeltaPayload.EdgeDelta> edgeDeltas = new ArrayList<>();
        for (int i = 0; i < layout.edges().size(); i++) {
            LayoutEdge le = layout.edges().get(i);
            String rawVal = sampleEdgeValue(level, layout, le);
            String val = session.pulseCatcher.formatTextWithPulse("e:" + i, rawVal, tick);
            if (!Objects.equals(session.lastEdgeValues[i], val)) {
                session.lastEdgeValues[i] = val;
                edgeDeltas.add(new TraceDeltaPayload.EdgeDelta(le.edgeId(), val));
            }
        }

        if (!nodeDeltas.isEmpty() || !edgeDeltas.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new TraceDeltaPayload(session.revision, nodeDeltas, edgeDeltas));
        }
        return true;
    }

    private static List<RawEdge> collectUpstream(ServerLevel level, LevelWireGraphHost host, NodeAddr receiverAddr) {
        BlockPos pos = PosUtil.toBlock(receiverAddr.pos());
        WireNode node = getLoadedNode(level, pos, receiverAddr.slot());
        if (node == null || node.getInputConnections().isEmpty()) {
            return List.of();
        }
        List<RawEdge> list = new ArrayList<>(node.getInputConnections().size());
        for (Map.Entry<String, WireConnection> e : node.getInputConnections().entrySet()) {
            String inputPortId = e.getKey();
            WireConnection conn = e.getValue();
            NodeAddr srcAddr = conn.resolveSourceAddr(receiverAddr.pos());
            boolean unloaded = !host.isPositionLoaded(srcAddr.pos());
            int color = resolvePortColor(node, inputPortId, PortDirection.INPUT, conn.colorRgb());
            list.add(new RawEdge(srcAddr, conn.sourcePort(), receiverAddr, inputPortId, color, unloaded));
        }
        return list;
    }

    private static List<RawEdge> collectDownstream(
            ServerLevel level,
            LevelWireGraphHost host,
            WireGraphEngine engine,
            NodeAddr sourceAddr
    ) {
        Set<WireGraphEngine.SubscriberRef> subs = engine.getSubscribers(sourceAddr);
        if (subs.isEmpty()) {
            return List.of();
        }
        WireNode srcNode = getLoadedNode(level, PosUtil.toBlock(sourceAddr.pos()), sourceAddr.slot());
        List<RawEdge> list = new ArrayList<>(subs.size());
        for (WireGraphEngine.SubscriberRef ref : subs) {
            int color = resolvePortColor(srcNode, ref.sourcePortId(), PortDirection.OUTPUT, PortType.NUMBER.colorRgb());
            boolean unloaded = !host.isPositionLoaded(sourceAddr.pos());
            list.add(new RawEdge(sourceAddr, ref.sourcePortId(), ref.receiverAddr(), ref.inputPortId(), color, unloaded));
        }
        return list;
    }

    private static int resolvePortColor(@Nullable WireNode node, String portId, PortDirection dir, int fallbackRgb) {
        if (node != null) {
            for (PortSpec spec : node.getPorts()) {
                if (spec.direction() == dir && spec.id().equals(portId)) {
                    return spec.type().colorRgb();
                }
            }
        }
        return fallbackRgb & 0xFFFFFF;
    }

    /**
     * Smart Block Naming priority:
     * (1) Custom user label, (2) Adjacent supporting block context for bridges/sensors,
     * (3) Standard node title + relative distance/direction from the center node.
     */
    private static String resolveSmartLabel(ServerLevel level, BlockPos pos, int slot, GridPos centerGrid) {
        if (!level.isLoaded(pos)) {
            return "Unloaded Node";
        }
        IWireNode endpoint = BrasswireCapabilities.resolveAnySide(level, pos, null);
        if (endpoint == null) {
            return level.getBlockState(pos).getBlock().getName().getString();
        }
        String rawTitle = endpoint.getInspectTitle(slot);
        if (rawTitle == null || rawTitle.isBlank()) {
            return level.getBlockState(pos).getBlock().getName().getString();
        }
        // Strip leading "[#N] " slot tag if present so cards stay clean (slot shown in subtitle)
        String cleanTitle = rawTitle.replaceFirst("^\\[#\\d+]\\s*", "");

        // If the block is a bridge/sensor mounted on a foreign block and has no custom label,
        // enrich with adjacent target block name (e.g. "Analog Redstone Bridge -> Lever")
        if (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
            String blockPath = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getKey(be.getBlockState().getBlock()).getPath();
            if (isBridgeOrSensor(blockPath) && !be.isSlotStateful(slot)) {
                String adj = findSupportingBlockName(level, pos, be.getBlockState());
                if (!adj.isEmpty()) {
                    return cleanTitle + " -> " + adj;
                }
            }
        }
        return cleanTitle;
    }

    private static String resolveSubtitle(ServerLevel level, BlockPos pos, int slot, GridPos centerGrid) {
        GridPos g = PosUtil.toGrid(pos);
        String dist = TraceFlowchartLayout.formatRelativeOffset(centerGrid, g);
        String slotStr = "";
        if (level.isLoaded(pos)) {
            if (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be && be.getOccupiedCount() > 1) {
                slotStr = "#" + (slot + 1);
            } else {
                IWireNode cap = BrasswireCapabilities.resolveAnySide(level, pos, null);
                if (cap != null && cap.getSlotCount() > 1) {
                    slotStr = "#" + (slot + 1);
                }
            }
        }
        if (!slotStr.isEmpty() && !dist.isEmpty()) {
            return slotStr + " " + dist;
        }
        return !slotStr.isEmpty() ? slotStr : dist;
    }

    private static boolean isBridgeOrSensor(String blockPath) {
        return switch (blockPath) {
            case "redstone_bridge", "wire_display_target", "wire_display_source",
                    "wire_redstone_link", "wire_logistics_bridge", "sable_vehicle_sensor" -> true;
            default -> false;
        };
    }

    private static String findSupportingBlockName(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return "";
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        Direction backDir = switch (face) {
            case FLOOR -> Direction.DOWN;
            case CEILING -> Direction.UP;
            case WALL -> state.getValue(AbstractWireBlock.FACING).getOpposite();
        };
        BlockPos supportPos = pos.relative(backDir);
        if (!level.isLoaded(supportPos)) {
            return "";
        }
        BlockState supportState = level.getBlockState(supportPos);
        if (supportState.isAir() || supportState.getBlock() instanceof AbstractWireBlock) {
            return "";
        }
        return supportState.getBlock().getName().getString();
    }

    private static String samplePrimaryValue(ServerLevel level, BlockPos pos, int slot) {
        if (!level.isLoaded(pos)) {
            return "UNLOADED";
        }
        WireNode node = getLoadedNode(level, pos, slot);
        if (node == null) {
            return "—";
        }
        WireGraphEngine engine = LevelWireGraphHost.get(level).engine();
        NodeAddr addr = NodeAddr.of(PosUtil.toGrid(pos), slot);
        // Prefer first output port value (respecting active Signal Override); fall back to first cached input
        for (PortSpec spec : node.getPorts()) {
            if (spec.direction() == PortDirection.OUTPUT) {
                WireValue eff = engine.getEffectiveOutputValue(addr, node, spec.id());
                return (eff != null ? eff : WireValue.ZERO).formatCompact();
            }
        }
        for (PortSpec spec : node.getPorts()) {
            if (spec.direction() == PortDirection.INPUT) {
                WireValue v = node.getCachedInputValue(spec.id());
                if (v != null) {
                    return v.formatCompact();
                }
            }
        }
        return "—";
    }

    private static String sampleEdgeValue(ServerLevel level, LayoutResult layout, LayoutEdge edge) {
        LayoutNode dstNode = layout.nodes().get(edge.targetIndex());
        BlockPos dstPos = PosUtil.toBlock(dstNode.addr().pos());
        WireNode dst = getLoadedNode(level, dstPos, dstNode.addr().slot());
        if (dst != null) {
            WireValue cached = dst.getCachedInputValue(edge.targetPort());
            if (cached != null) {
                return cached.formatCompact();
            }
        }
        LayoutNode srcNode = layout.nodes().get(edge.sourceIndex());
        BlockPos srcPos = PosUtil.toBlock(srcNode.addr().pos());
        WireNode src = getLoadedNode(level, srcPos, srcNode.addr().slot());
        if (src != null) {
            WireValue eff = LevelWireGraphHost.get(level).engine()
                    .getEffectiveOutputValue(srcNode.addr(), src, edge.sourcePort());
            return (eff != null ? eff : WireValue.ZERO).formatCompact();
        }
        return edge.unloadedSource() ? "UNLOADED" : "0";
    }

    private static int sampleStatusMask(ServerLevel level, LevelWireGraphHost host, NodeAddr addr) {
        int mask = 0;
        BlockPos pos = PosUtil.toBlock(addr.pos());
        if (!level.isLoaded(pos)) {
            return TraceTopologyPayload.FLAG_UNLOADED;
        }
        WireNode node = getLoadedNode(level, pos, addr.slot());
        if (node != null) {
            for (WireConnection conn : node.getInputConnections().values()) {
                if (!host.isPositionLoaded(conn.resolveSourcePos(addr.pos()))) {
                    mask |= TraceTopologyPayload.FLAG_UNLOADED;
                    break;
                }
            }
        }
        if (host.engine().wasDeferredForCycle(addr)) {
            mask |= TraceTopologyPayload.FLAG_CYCLE;
        }
        if (host.engine().isScopeThrottled(host.getScopeKey(addr.pos()))) {
            mask |= TraceTopologyPayload.FLAG_THROTTLED;
        }
        if (SableHelper.isInSubLevel(level, pos)) {
            mask |= TraceTopologyPayload.FLAG_SUBLEVEL;
        }
        if (host.engine().hasAnyOverrideForNode(addr)) {
            mask |= TraceTopologyPayload.FLAG_OVERRIDDEN;
        }
        return mask;
    }

    @Nullable
    private static WireNode getLoadedNode(ServerLevel level, BlockPos pos, int slot) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        IWireNode endpoint = BrasswireCapabilities.resolveAnySide(level, pos, null);
        return endpoint != null ? endpoint.getNodeForSlot(slot) : null;
    }

    private static double getReach(ServerPlayer player) {
        net.minecraft.world.item.ItemStack held = WiringToolItem.findHeldTool(player);
        if (!held.isEmpty()) {
            return WiringToolItem.getEffectiveReach(held);
        }
        return BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
    }
}
