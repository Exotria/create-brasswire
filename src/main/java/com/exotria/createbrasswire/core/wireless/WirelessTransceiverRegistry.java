package com.exotria.createbrasswire.core.wireless;

import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure-Java per-dimension keyed wireless bus backing {@code Short-Range Keyed Wireless Transceiver}
 * ({@code chip:wireless_transceiver}, Tier 2).
 *
 * <p>Private/keyed by default: requires a non-empty {@code networkKey} + integer {@code channel}
 * ({@code 0..999}) and enforces symmetric world-space range ({@code 8..128} blocks, default {@code 64}).
 * Event-driven notifications return callbacks instead of synchronously re-entering graph evaluation
 * so bidirectional loops remain cycle-safe.
 */
public final class WirelessTransceiverRegistry {

    public static final double MIN_RANGE = 8.0;
    public static final double MAX_RANGE = 128.0;
    public static final double DEFAULT_RANGE = 64.0;
    public static final int MAX_CHANNEL = 999;
    public static final int MAX_KEY_LENGTH = 32;

    public record BusKey(String dimensionId, String networkKey, int channel) {}

    public record Endpoint(
            NodeAddr addr,
            Vec3d worldPos,
            double rangeBlocks,
            boolean transmitting,
            WireValue txValue,
            Runnable onNotify
    ) {}

    public record ReceiveState(
            boolean linked,
            double signalStrength,
            WireValue rxValue
    ) {
        public static final ReceiveState UNLINKED = new ReceiveState(false, 0.0, WireValue.ZERO);
    }

    private static final Map<BusKey, Map<NodeAddr, Endpoint>> BUSES = new ConcurrentHashMap<>();

    private WirelessTransceiverRegistry() {}

    public static String sanitizeKey(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return trimmed.length() > MAX_KEY_LENGTH ? trimmed.substring(0, MAX_KEY_LENGTH) : trimmed;
    }

    public static int clampChannel(double raw) {
        if (!Double.isFinite(raw)) {
            return 0;
        }
        int c = (int) Math.rint(raw);
        return Math.max(0, Math.min(MAX_CHANNEL, c));
    }

    public static double clampRange(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_RANGE;
        }
        return Math.max(MIN_RANGE, Math.min(MAX_RANGE, raw));
    }

    /**
     * Registers or updates an endpoint on {@code (dimensionId, networkKey, channel)} and returns
     * peer notification callbacks that should be scheduled (never invoked synchronously inside
     * another node's evaluation unless already deferred by the caller).
     */
    public static List<Runnable> registerOrUpdate(
            String dimensionId,
            String networkKey,
            int channel,
            NodeAddr addr,
            Vec3d worldPos,
            double rangeBlocks,
            boolean transmitting,
            WireValue txValue,
            Runnable onNotify
    ) {
        String key = sanitizeKey(networkKey);
        if (dimensionId == null || dimensionId.isEmpty() || key.isEmpty() || addr == null || worldPos == null) {
            return List.of();
        }
        int ch = clampChannel(channel);
        double range = clampRange(rangeBlocks);
        WireValue safeVal = txValue == null ? WireValue.ZERO : txValue;

        BusKey busKey = new BusKey(dimensionId, key, ch);
        Map<NodeAddr, Endpoint> members = BUSES.computeIfAbsent(busKey, k -> new ConcurrentHashMap<>());
        Endpoint prev = members.get(addr);
        Endpoint next = new Endpoint(addr, worldPos, range, transmitting, safeVal, onNotify);
        members.put(addr, next);

        boolean changed = prev == null
                || prev.transmitting() != next.transmitting()
                || !Objects.equals(prev.txValue(), next.txValue())
                || Math.abs(prev.rangeBlocks() - next.rangeBlocks()) > 1e-4
                || distSq(prev.worldPos(), next.worldPos()) > 0.01;

        if (!changed) {
            return List.of();
        }
        return collectPeerCallbacks(members, addr);
    }

    public static List<Runnable> unregister(String dimensionId, String networkKey, int channel, NodeAddr addr) {
        String key = sanitizeKey(networkKey);
        if (dimensionId == null || key.isEmpty() || addr == null) {
            return List.of();
        }
        BusKey busKey = new BusKey(dimensionId, key, clampChannel(channel));
        Map<NodeAddr, Endpoint> members = BUSES.get(busKey);
        if (members == null) {
            return List.of();
        }
        Endpoint removed = members.remove(addr);
        if (removed == null) {
            return List.of();
        }
        List<Runnable> peers = collectPeerCallbacks(members, addr);
        if (members.isEmpty()) {
            BUSES.remove(busKey, members);
        }
        return peers;
    }

    /** Resolves incoming {@link ReceiveState} from the nearest in-range peer on the same keyed channel. */
    public static ReceiveState resolveReceive(
            String dimensionId,
            String networkKey,
            int channel,
            NodeAddr selfAddr,
            Vec3d selfPos,
            double selfRange
    ) {
        String key = sanitizeKey(networkKey);
        if (dimensionId == null || key.isEmpty() || selfAddr == null || selfPos == null) {
            return ReceiveState.UNLINKED;
        }
        BusKey busKey = new BusKey(dimensionId, key, clampChannel(channel));
        Map<NodeAddr, Endpoint> members = BUSES.get(busKey);
        if (members == null || members.isEmpty()) {
            return ReceiveState.UNLINKED;
        }

        double clampedSelfRange = clampRange(selfRange);
        boolean anyLinked = false;
        double bestSignal = 0.0;
        double bestTxDistSq = Double.POSITIVE_INFINITY;
        WireValue bestTxValue = WireValue.ZERO;

        for (Endpoint peer : members.values()) {
            if (selfAddr.equals(peer.addr())) {
                continue;
            }
            double effectiveRange = Math.min(clampedSelfRange, peer.rangeBlocks());
            double dSq = distSq(selfPos, peer.worldPos());
            if (dSq > effectiveRange * effectiveRange) {
                continue;
            }
            anyLinked = true;
            double dist = Math.sqrt(dSq);
            double sig = Math.max(0.0, Math.min(1.0, 1.0 - (dist / effectiveRange)));
            if (sig > bestSignal) {
                bestSignal = sig;
            }
            if (peer.transmitting() && dSq < bestTxDistSq) {
                bestTxDistSq = dSq;
                bestTxValue = peer.txValue();
            }
        }

        if (!anyLinked) {
            return ReceiveState.UNLINKED;
        }
        return new ReceiveState(true, bestSignal, bestTxValue);
    }

    public record SniffedSignal(
            String networkKey,
            int channel,
            Vec3d worldPos,
            double distance,
            double signalStrength
    ) {}

    /**
     * Returns all active wireless transmitters within {@code maxRadius} blocks of {@code listenerPos},
     * sorted strongest-signal first for the Tier 2 {@code Handheld Brass Spectrum Analyzer}.
     */
    public static List<SniffedSignal> sniffActiveTransmitters(String dimensionId, Vec3d listenerPos, double maxRadius) {
        if (dimensionId == null || listenerPos == null || maxRadius <= 0.0) {
            return List.of();
        }
        List<SniffedSignal> hits = new ArrayList<>();
        for (Map.Entry<BusKey, Map<NodeAddr, Endpoint>> entry : BUSES.entrySet()) {
            BusKey bk = entry.getKey();
            if (!dimensionId.equals(bk.dimensionId())) {
                continue;
            }
            for (Endpoint ep : entry.getValue().values()) {
                if (!ep.transmitting()) {
                    continue;
                }
                double dist = Math.sqrt(distSq(listenerPos, ep.worldPos()));
                double effRange = Math.min(maxRadius, ep.rangeBlocks());
                if (dist <= effRange + 1e-6) {
                    double strength = Math.max(0.0, Math.min(1.0, 1.0 - (dist / Math.max(1.0, effRange))));
                    hits.add(new SniffedSignal(bk.networkKey(), bk.channel(), ep.worldPos(), dist, strength));
                }
            }
        }
        hits.sort((a, b) -> Double.compare(b.signalStrength(), a.signalStrength()));
        return hits;
    }

    public static void clearDimension(String dimensionId) {
        if (dimensionId == null) {
            return;
        }
        BUSES.keySet().removeIf(k -> dimensionId.equals(k.dimensionId()));
    }

    public static void clearAll() {
        BUSES.clear();
    }

    private static List<Runnable> collectPeerCallbacks(Map<NodeAddr, Endpoint> members, NodeAddr exclude) {
        List<Runnable> list = new ArrayList<>();
        for (Endpoint ep : members.values()) {
            if (!exclude.equals(ep.addr()) && ep.onNotify() != null) {
                list.add(ep.onNotify());
            }
        }
        return list;
    }

    private static double distSq(Vec3d a, Vec3d b) {
        double dx = a.x() - b.x();
        double dy = a.y() - b.y();
        double dz = a.z() - b.z();
        return dx * dx + dy * dy + dz * dz;
    }
}
