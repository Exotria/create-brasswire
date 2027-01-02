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
import com.exotria.createbrasswire.core.tool.PulseCatcher;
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
 * Manages on-demand live HUD inspection subscriptions (max 1 target per player, pushed at <= 5 Hz on change),
 * with per-tick {@link PulseCatcher} edge capture so 1-tick pulses stretch visibly for ~0.5s.
 */
public final class InspectSubscriptionManager {

    private static final int PUSH_INTERVAL_TICKS = 4; // 5 Hz

    private static final class Subscription {
        final BlockPos pos;
        final int slot;
        final PulseCatcher pulseCatcher = new PulseCatcher();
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
        pushIfChanged(player, SUBSCRIPTIONS.get(player.getUUID()), true);
    }

    public static void unsubscribe(ServerPlayer player) {
        SUBSCRIPTIONS.remove(player.getUUID());
    }

    public static void onPlayerLoggedOut(UUID playerId) {
        SUBSCRIPTIONS.remove(playerId);
    }

    public static void tickServer(MinecraftServer server) {
        if (SUBSCRIPTIONS.isEmpty()) {
            return;
        }
        boolean pushNow = server.getTickCount() % PUSH_INTERVAL_TICKS == 0;
        Iterator<Map.Entry<UUID, Subscription>> it = SUBSCRIPTIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Subscription> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.isRemoved()) {
                it.remove();
                continue;
            }
            if (!pushIfChanged(player, entry.getValue(), pushNow)) {
                it.remove();
            }
        }
    }

    private static boolean pushIfChanged(ServerPlayer player, Subscription sub, boolean pushNow) {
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

        // Always sample PulseCatcher on active targets every tick so 1-tick pulses are never missed
        long tick = level.getGameTime();
        samplePulses(level, sub, node, tick);
        if (!pushNow) {
            return true;
        }

        InspectValuesPayload snapshot = buildSnapshot(level, sub, endpoint, node, tick);
        if (!Objects.equals(sub.lastSent, snapshot)) {
            sub.lastSent = snapshot;
            PacketDistributor.sendToPlayer(player, snapshot);
        }
        return true;
    }

    private static void samplePulses(ServerLevel level, Subscription sub, WireNode node, long tick) {
        LevelWireGraphHost host = LevelWireGraphHost.get(level);
        NodeAddr addr = NodeAddr.of(PosUtil.toGrid(sub.pos), sub.slot);
        for (PortSpec spec : node.getPorts()) {
            if (spec.direction() == PortDirection.INPUT) {
                WireValue val = node.getCachedInputValue(spec.id());
                if (val == null) val = spec.defaultValue();
                sub.pulseCatcher.sample("in:" + spec.id(), val, tick);
            } else {
                WireValue val = host.engine().getEffectiveOutputValue(addr, node, spec.id());
                if (val == null) val = node.getOutputValue(spec.id());
                sub.pulseCatcher.sample("out:" + spec.id(), val, tick);
            }
        }
    }

    private static InspectValuesPayload buildSnapshot(
            ServerLevel level,
            Subscription sub,
            IWireNode endpoint,
            WireNode node,
            long tick
    ) {
        BlockPos pos = sub.pos;
        int slot = sub.slot;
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
                        spec.displayName(),
                        spec.type().colorRgb(),
                        sub.pulseCatcher.formatWithPulse("in:" + spec.id(), val, tick),
                        srcInfo
                ));
            } else {
                WireValue val = host.engine().getEffectiveOutputValue(addr, node, spec.id());
                if (val == null) {
                    val = node.getOutputValue(spec.id());
                }
                outputs.add(new InspectValuesPayload.PortLine(
                        spec.displayName(),
                        spec.type().colorRgb(),
                        sub.pulseCatcher.formatWithPulse("out:" + spec.id(), val, tick),
                        ""
                ));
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
