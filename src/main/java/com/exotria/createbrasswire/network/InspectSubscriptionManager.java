package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages on-demand live HUD inspection subscriptions (max 1 target per player, pushed at <= 5 Hz on change).
 */
public final class InspectSubscriptionManager {

    private static final int PUSH_INTERVAL_TICKS = 4; // 5 Hz

    private static final class Subscription {
        final BlockPos pos;
        final int slot;
        InspectValuesPayload lastSent;

        Subscription(BlockPos pos, int slot) {
            this.pos = pos;
            this.slot = slot;
        }
    }

    private static final Map<UUID, Subscription> SUBSCRIPTIONS = new ConcurrentHashMap<>();

    private InspectSubscriptionManager() {}

    public static void subscribe(ServerPlayer player, BlockPos pos, int slot) {
        SUBSCRIPTIONS.put(player.getUUID(), new Subscription(pos, Math.max(0, slot)));
        pushIfChanged(player, SUBSCRIPTIONS.get(player.getUUID()));
    }

    public static void unsubscribe(ServerPlayer player) {
        SUBSCRIPTIONS.remove(player.getUUID());
    }

    public static void onPlayerLoggedOut(UUID playerId) {
        SUBSCRIPTIONS.remove(playerId);
    }

    public static void tickServer(MinecraftServer server) {
        if (SUBSCRIPTIONS.isEmpty() || server.getTickCount() % PUSH_INTERVAL_TICKS != 0) {
            return;
        }
        Iterator<Map.Entry<UUID, Subscription>> it = SUBSCRIPTIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Subscription> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.isRemoved()) {
                it.remove();
                continue;
            }
            if (!pushIfChanged(player, entry.getValue())) {
                it.remove();
            }
        }
    }

    private static boolean pushIfChanged(ServerPlayer player, Subscription sub) {
        ServerLevel level = player.serverLevel();
        net.minecraft.world.item.ItemStack held = WiringToolItem.findHeldTool(player);
        double maxReach = !held.isEmpty()
                ? WiringToolItem.getEffectiveReach(held)
                : (BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0);
        double maxDist = maxReach + 4.0;
        if (SableHelper.distanceSquared(level, player.getEyePosition(), Vec3.atCenterOf(sub.pos)) > maxDist * maxDist) {
            return false;
        }
        if (!level.isLoaded(sub.pos)) {
            return false;
        }
        IWireNode endpoint = BrasswireCapabilities.resolveAnySide(level, sub.pos, null);
        if (endpoint == null) {
            return false;
        }
        WireNode node = endpoint.getNodeForSlot(sub.slot);
        if (node == null) {
            return false;
        }

        InspectValuesPayload snapshot = buildSnapshot(level, sub.pos, sub.slot, endpoint, node);
        if (!Objects.equals(sub.lastSent, snapshot)) {
            sub.lastSent = snapshot;
            PacketDistributor.sendToPlayer(player, snapshot);
        }
        return true;
    }

    private static InspectValuesPayload buildSnapshot(
            ServerLevel level,
            BlockPos pos,
            int slot,
            IWireNode endpoint,
            WireNode node
    ) {
        LevelWireGraphHost host = LevelWireGraphHost.get(level);
        GridPos gridPos = PosUtil.toGrid(pos);
        NodeAddr addr = NodeAddr.of(gridPos, slot);
        List<InspectValuesPayload.PortLine> inputs = new ArrayList<>();
        List<InspectValuesPayload.PortLine> outputs = new ArrayList<>();
        List<String> badges = new ArrayList<>();

        boolean anyUnloaded = false;
        Map<String, WireConnection> conns = node.getInputConnections();
        for (PortSpec spec : node.getPorts()) {
            if (spec.direction() == PortDirection.INPUT) {
                WireConnection conn = conns.get(spec.id());
                String srcInfo;
                WireValue val;
                if (conn != null) {
                    GridPos srcPos = conn.resolveSourcePos(gridPos);
                    String slotSuffix = conn.sourceSlot() > 0 ? "#" + (conn.sourceSlot() + 1) : "";
                    if (!host.isPositionLoaded(srcPos)) {
                        anyUnloaded = true;
                        val = node.getCachedInputValue(spec.id());
                        if (val == null) val = spec.defaultValue();
                        srcInfo = "<- " + conn.sourcePort() + slotSuffix + " (unloaded)";
                    } else {
                        val = node.getCachedInputValue(spec.id());
                        if (val == null) val = spec.defaultValue();
                        srcInfo = "<- " + conn.sourcePort() + slotSuffix;
                    }
                } else {
                    WireValue c = node.getConstantOverride(spec.id());
                    if (c != null) {
                        val = c;
                        srcInfo = "[const]";
                    } else {
                        val = spec.defaultValue();
                        srcInfo = "";
                    }
                }
                inputs.add(new InspectValuesPayload.PortLine(
                        spec.displayName(), spec.type().colorRgb(), val.formatCompact(), srcInfo));
            } else {
                WireValue val = host.engine().getEffectiveOutputValue(addr, node, spec.id());
                if (val == null) {
                    val = node.getOutputValue(spec.id());
                }
                outputs.add(new InspectValuesPayload.PortLine(
                        spec.displayName(), spec.type().colorRgb(), val.formatCompact(), ""));
            }
        }

        if (anyUnloaded) {
            badges.add("Unloaded Source");
        }
        if (host.engine().wasDeferredForCycle(addr)) {
            badges.add("Deferred (Cycle)");
        }
        if (host.engine().isScopeThrottled(host.getScopeKey(gridPos))) {
            badges.add("Throttled");
        }
        if (SableHelper.isInSubLevel(level, pos)) {
            badges.add("Sublevel");
        }
        String extra = endpoint.getExtraStatusBadge(slot);
        if (extra != null && !extra.isEmpty()) {
            badges.add(extra);
        }

        String rawTitle = endpoint.getInspectTitle(slot);
        String title = (rawTitle == null || rawTitle.isBlank())
                ? level.getBlockState(pos).getBlock().getName().getString()
                : rawTitle;
        return new InspectValuesPayload(pos, slot, title, inputs, outputs, badges);
    }
}
