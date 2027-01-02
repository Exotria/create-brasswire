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
    public static final double MAST_MIN_RANGE = 16.0;
    public static final double MAST_MAX_RANGE = 256.0;
    public static final double MAST_DEFAULT_RANGE = 128.0;
    public static final int MAX_CHANNEL = 999;
    public static final int MAX_KEY_LENGTH = 32;
    public static final int INTERDIM_CHANNELS = 4;
    public static final int MUX_CHANNELS = 8;
    public static final String OPEN_BAND_KEY = "__open__";

    public record BusKey(String dimensionId, String networkKey, int channel) {}

    public record InterdimBusKey(String networkKey, int channel) {}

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

    public record InterdimEndpoint(
            NodeAddr addr,
            String dimensionId,
            Vec3d worldPos,
            boolean transmitting,
            List<WireValue> txChannels,
            Runnable onNotify
    ) {}

    public record InterdimReceiveState(
            boolean linked,
            double signalStrength,
            boolean crossDim,
            String partnerDim,
            List<WireValue> rxChannels
    ) {
        public static final InterdimReceiveState UNLINKED =
                new InterdimReceiveState(false, 0.0, false, "", zeroChannels(INTERDIM_CHANNELS));
    }

    public record MuxEndpoint(
            NodeAddr addr,
            Vec3d worldPos,
            double rangeBlocks,
            boolean transmitting,
            List<WireValue> txChannels,
            Runnable onNotify
    ) {}

    public record MuxReceiveState(
            boolean linked,
            double signalStrength,
            List<WireValue> rxChannels
    ) {
        public static final MuxReceiveState UNLINKED =
                new MuxReceiveState(false, 0.0, zeroChannels(MUX_CHANNELS));
    }

    private static final Map<BusKey, Map<NodeAddr, Endpoint>> BUSES = new ConcurrentHashMap<>();
    private static final Map<InterdimBusKey, Map<String, InterdimEndpoint>> INTERDIM_BUSES = new ConcurrentHashMap<>();
    private static final Map<BusKey, Map<NodeAddr, MuxEndpoint>> MUX_BUSES = new ConcurrentHashMap<>();

    private WirelessTransceiverRegistry() {}

    public static List<WireValue> zeroChannels(int count) {
        List<WireValue> zeros = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            zeros.add(WireValue.ZERO);
        }
        return List.copyOf(zeros);
    }

    public static List<WireValue> sanitizeChannels(List<WireValue> raw, int count) {
        List<WireValue> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            WireValue v = (raw != null && i < raw.size() && raw.get(i) != null) ? raw.get(i) : WireValue.ZERO;
            out.add(v);
        }
        return List.copyOf(out);
    }

    public static String sanitizeKey(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return trimmed.length() > MAX_KEY_LENGTH ? trimmed.substring(0, MAX_KEY_LENGTH) : trimmed;
    }

    public static boolean isOpenBandKey(String key) {
        return OPEN_BAND_KEY.equals(key);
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

    public static double clampMastRange(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return MAST_DEFAULT_RANGE;
        }
        return Math.max(MAST_MIN_RANGE, Math.min(MAST_MAX_RANGE, raw));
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

    /** Resolves incoming {@link ReceiveState} from the nearest in-range peer on the same keyed/open channel. */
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

    // ---- Interdimensional Radio Relay (Keyed cross-dimension bus, 4 typed channels) ----

    private static String interdimMemberId(String dimensionId, NodeAddr addr) {
        return dimensionId + "|" + addr.pos().x() + "," + addr.pos().y() + "," + addr.pos().z() + "#" + addr.slot();
    }

    public static List<Runnable> registerOrUpdateInterdim(
            String dimensionId,
            String networkKey,
            int channel,
            NodeAddr addr,
            Vec3d worldPos,
            boolean transmitting,
            List<WireValue> txChannels,
            Runnable onNotify
    ) {
        String key = sanitizeKey(networkKey);
        if (dimensionId == null || dimensionId.isEmpty() || key.isEmpty() || isOpenBandKey(key) || addr == null || worldPos == null) {
            return List.of();
        }
        int ch = clampChannel(channel);
        List<WireValue> safeChannels = sanitizeChannels(txChannels, INTERDIM_CHANNELS);
        InterdimBusKey busKey = new InterdimBusKey(key, ch);
        Map<String, InterdimEndpoint> members = INTERDIM_BUSES.computeIfAbsent(busKey, k -> new ConcurrentHashMap<>());
        String selfId = interdimMemberId(dimensionId, addr);
        InterdimEndpoint prev = members.get(selfId);
        InterdimEndpoint next = new InterdimEndpoint(addr, dimensionId, worldPos, transmitting, safeChannels, onNotify);
        members.put(selfId, next);

        boolean changed = prev == null
                || prev.transmitting() != next.transmitting()
                || !Objects.equals(prev.txChannels(), next.txChannels())
                || !Objects.equals(prev.dimensionId(), next.dimensionId());
        if (!changed) {
            return List.of();
        }
        List<Runnable> callbacks = new ArrayList<>();
        for (Map.Entry<String, InterdimEndpoint> e : members.entrySet()) {
            if (!selfId.equals(e.getKey()) && e.getValue().onNotify() != null) {
                callbacks.add(e.getValue().onNotify());
            }
        }
        return callbacks;
    }

    public static List<Runnable> unregisterInterdim(String dimensionId, String networkKey, int channel, NodeAddr addr) {
        String key = sanitizeKey(networkKey);
        if (dimensionId == null || key.isEmpty() || addr == null) {
            return List.of();
        }
        InterdimBusKey busKey = new InterdimBusKey(key, clampChannel(channel));
        Map<String, InterdimEndpoint> members = INTERDIM_BUSES.get(busKey);
        if (members == null) {
            return List.of();
        }
        String selfId = interdimMemberId(dimensionId, addr);
        InterdimEndpoint removed = members.remove(selfId);
        if (removed == null) {
            return List.of();
        }
        List<Runnable> callbacks = new ArrayList<>();
        for (InterdimEndpoint ep : members.values()) {
            if (ep.onNotify() != null) {
                callbacks.add(ep.onNotify());
            }
        }
        if (members.isEmpty()) {
            INTERDIM_BUSES.remove(busKey, members);
        }
        return callbacks;
    }

    public static InterdimReceiveState resolveInterdimReceive(
            String dimensionId,
            String networkKey,
            int channel,
            NodeAddr selfAddr
    ) {
        String key = sanitizeKey(networkKey);
        if (dimensionId == null || key.isEmpty() || isOpenBandKey(key) || selfAddr == null) {
            return InterdimReceiveState.UNLINKED;
        }
        InterdimBusKey busKey = new InterdimBusKey(key, clampChannel(channel));
        Map<String, InterdimEndpoint> members = INTERDIM_BUSES.get(busKey);
        if (members == null || members.isEmpty()) {
            return InterdimReceiveState.UNLINKED;
        }
        String selfId = interdimMemberId(dimensionId, selfAddr);
        InterdimEndpoint bestAny = null;
        InterdimEndpoint bestTx = null;
        for (Map.Entry<String, InterdimEndpoint> e : members.entrySet()) {
            if (selfId.equals(e.getKey())) {
                continue;
            }
            InterdimEndpoint peer = e.getValue();
            if (bestAny == null) {
                bestAny = peer;
            }
            if (peer.transmitting()) {
                if (bestTx == null || (!dimensionId.equals(peer.dimensionId()) && dimensionId.equals(bestTx.dimensionId()))) {
                    bestTx = peer;
                }
            }
        }
        if (bestAny == null) {
            return InterdimReceiveState.UNLINKED;
        }
        InterdimEndpoint chosen = bestTx != null ? bestTx : bestAny;
        boolean cross = !dimensionId.equals(chosen.dimensionId());
        double sig = cross ? 0.95 : 1.0;
        List<WireValue> rx = bestTx != null ? bestTx.txChannels() : zeroChannels(INTERDIM_CHANNELS);
        return new InterdimReceiveState(true, sig, cross, chosen.dimensionId(), rx);
    }

    // ---- Multiplexed Telemetry Bundle Mast (Tier 3, 8 typed channels, up to 256m) ----

    public static List<Runnable> registerOrUpdateMux(
            String dimensionId,
            String networkKey,
            int channel,
            NodeAddr addr,
            Vec3d worldPos,
            double rangeBlocks,
            boolean transmitting,
            List<WireValue> txChannels,
            Runnable onNotify
    ) {
        String key = sanitizeKey(networkKey);
        if (dimensionId == null || dimensionId.isEmpty() || key.isEmpty() || addr == null || worldPos == null) {
            return List.of();
        }
        int ch = clampChannel(channel);
        double range = clampMastRange(rangeBlocks);
        List<WireValue> safeChannels = sanitizeChannels(txChannels, MUX_CHANNELS);

        BusKey busKey = new BusKey(dimensionId, key, ch);
        Map<NodeAddr, MuxEndpoint> members = MUX_BUSES.computeIfAbsent(busKey, k -> new ConcurrentHashMap<>());
        MuxEndpoint prev = members.get(addr);
        MuxEndpoint next = new MuxEndpoint(addr, worldPos, range, transmitting, safeChannels, onNotify);
        members.put(addr, next);

        boolean changed = prev == null
                || prev.transmitting() != next.transmitting()
                || !Objects.equals(prev.txChannels(), next.txChannels())
                || Math.abs(prev.rangeBlocks() - next.rangeBlocks()) > 1e-4
                || distSq(prev.worldPos(), next.worldPos()) > 0.01;
        if (!changed) {
            return List.of();
        }
        List<Runnable> callbacks = new ArrayList<>();
        for (MuxEndpoint ep : members.values()) {
            if (!addr.equals(ep.addr()) && ep.onNotify() != null) {
                callbacks.add(ep.onNotify());
            }
        }
        return callbacks;
    }

    public static List<Runnable> unregisterMux(String dimensionId, String networkKey, int channel, NodeAddr addr) {
        String key = sanitizeKey(networkKey);
        if (dimensionId == null || key.isEmpty() || addr == null) {
            return List.of();
        }
        BusKey busKey = new BusKey(dimensionId, key, clampChannel(channel));
        Map<NodeAddr, MuxEndpoint> members = MUX_BUSES.get(busKey);
        if (members == null) {
            return List.of();
        }
        MuxEndpoint removed = members.remove(addr);
        if (removed == null) {
            return List.of();
        }
        List<Runnable> callbacks = new ArrayList<>();
        for (MuxEndpoint ep : members.values()) {
            if (ep.onNotify() != null) {
                callbacks.add(ep.onNotify());
            }
        }
        if (members.isEmpty()) {
            MUX_BUSES.remove(busKey, members);
        }
        return callbacks;
    }

    public static MuxReceiveState resolveMuxReceive(
            String dimensionId,
            String networkKey,
            int channel,
            NodeAddr selfAddr,
            Vec3d selfPos,
            double selfRange
    ) {
        String key = sanitizeKey(networkKey);
        if (dimensionId == null || key.isEmpty() || selfAddr == null || selfPos == null) {
            return MuxReceiveState.UNLINKED;
        }
        BusKey busKey = new BusKey(dimensionId, key, clampChannel(channel));
        Map<NodeAddr, MuxEndpoint> members = MUX_BUSES.get(busKey);
        if (members == null || members.isEmpty()) {
            return MuxReceiveState.UNLINKED;
        }

        double clampedSelfRange = clampMastRange(selfRange);
        boolean anyLinked = false;
        double bestSignal = 0.0;
        double bestTxDistSq = Double.POSITIVE_INFINITY;
        List<WireValue> bestTxValues = zeroChannels(MUX_CHANNELS);

        for (MuxEndpoint peer : members.values()) {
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
                bestTxValues = peer.txChannels();
            }
        }
        if (!anyLinked) {
            return MuxReceiveState.UNLINKED;
        }
        return new MuxReceiveState(true, bestSignal, bestTxValues);
    }

    public record SniffedSignal(
            String networkKey,
            int channel,
            Vec3d worldPos,
            double distance,
            double signalStrength
    ) {
        public boolean isOpenBand() {
            return "OPEN".equals(networkKey) || OPEN_BAND_KEY.equals(networkKey);
        }
    }

    /**
     * Returns all active wireless transmitters (single-channel &amp; multiplexed masts, keyed or
     * Open-Band Pirate Radio) within {@code maxRadius} blocks of {@code listenerPos}, sorted
     * strongest-signal first for the Tier 2 {@code Handheld Brass Spectrum Analyzer}.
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
            String displayKey = isOpenBandKey(bk.networkKey()) ? "OPEN" : bk.networkKey();
            for (Endpoint ep : entry.getValue().values()) {
                if (!ep.transmitting()) {
                    continue;
                }
                double dist = Math.sqrt(distSq(listenerPos, ep.worldPos()));
                double effRange = Math.min(maxRadius, ep.rangeBlocks());
                if (dist <= effRange + 1e-6) {
                    double strength = Math.max(0.0, Math.min(1.0, 1.0 - (dist / Math.max(1.0, effRange))));
                    hits.add(new SniffedSignal(displayKey, bk.channel(), ep.worldPos(), dist, strength));
                }
            }
        }
        for (Map.Entry<BusKey, Map<NodeAddr, MuxEndpoint>> entry : MUX_BUSES.entrySet()) {
            BusKey bk = entry.getKey();
            if (!dimensionId.equals(bk.dimensionId())) {
                continue;
            }
            String displayKey = isOpenBandKey(bk.networkKey()) ? "OPEN-MUX" : bk.networkKey() + "[MUX]";
            for (MuxEndpoint ep : entry.getValue().values()) {
                if (!ep.transmitting()) {
                    continue;
                }
                double dist = Math.sqrt(distSq(listenerPos, ep.worldPos()));
                double effRange = Math.min(maxRadius, ep.rangeBlocks());
                if (dist <= effRange + 1e-6) {
                    double strength = Math.max(0.0, Math.min(1.0, 1.0 - (dist / Math.max(1.0, effRange))));
                    hits.add(new SniffedSignal(displayKey, bk.channel(), ep.worldPos(), dist, strength));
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
        MUX_BUSES.keySet().removeIf(k -> dimensionId.equals(k.dimensionId()));
        List<Runnable> interdimNotify = new ArrayList<>();
        for (Map.Entry<InterdimBusKey, Map<String, InterdimEndpoint>> entry : INTERDIM_BUSES.entrySet()) {
            Map<String, InterdimEndpoint> members = entry.getValue();
            boolean removedAny = members.values().removeIf(ep -> dimensionId.equals(ep.dimensionId()));
            if (removedAny) {
                for (InterdimEndpoint remaining : members.values()) {
                    if (remaining.onNotify() != null) {
                        interdimNotify.add(remaining.onNotify());
                    }
                }
                if (members.isEmpty()) {
                    INTERDIM_BUSES.remove(entry.getKey(), members);
                }
            }
        }
        for (Runnable r : interdimNotify) {
            r.run();
        }
    }

    public static void clearAll() {
        BUSES.clear();
        MUX_BUSES.clear();
        INTERDIM_BUSES.clear();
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
