package com.exotria.createbrasswire.core.bus;

import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Pure-Java per-dimension event-driven registry powering:
 * <ul>
 *   <li>{@code Optical Brass Conduits}: 8-channel typed {@code ANY} passthrough bus between rooms/decks</li>
 *   <li>{@code Local Batch Reader}: {@code Sum}, {@code Avg}, {@code Min}, {@code Max}, {@code Count}
 *       aggregation across identically named local group members</li>
 *   <li>{@code Action Group Broadcaster}: lockstep command fan-out to all receivers sharing a group name</li>
 * </ul>
 *
 * <p>Zero idle polling and zero world scanning — callbacks fire only when a member's value mutates.
 */
public final class LocalGroupBusRegistry {

    public static final int CONDUIT_CHANNELS = 8;
    public static final double DEFAULT_RADIUS = 48.0;
    public static final double MAX_RADIUS = 64.0;
    public static final double MIN_RADIUS = 4.0;

    private static final Map<String, Map<String, ConduitEntry>> CONDUITS_BY_DIM = new HashMap<>();
    private static final Map<String, Map<String, BatchEntry>> BATCH_BY_DIM = new HashMap<>();
    private static final Map<String, Map<String, ActionEntry>> ACTION_BY_DIM = new HashMap<>();

    private LocalGroupBusRegistry() {}

    public static double clampRadius(double r) {
        if (!Double.isFinite(r)) {
            return DEFAULT_RADIUS;
        }
        return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, r));
    }

    public static String normalizeKey(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    public static void clearDimension(String dimId) {
        if (dimId == null) return;
        CONDUITS_BY_DIM.remove(dimId);
        BATCH_BY_DIM.remove(dimId);
        ACTION_BY_DIM.remove(dimId);
    }

    public static void clearAll() {
        CONDUITS_BY_DIM.clear();
        BATCH_BY_DIM.clear();
        ACTION_BY_DIM.clear();
    }

    // ---- 1. Optical Brass Conduit 8-Channel Passthrough Bus ----

    public static final class ConduitEntry {
        public final String nodeId;
        public final String busId;
        public final Vec3d pos;
        public final double radius;
        public final WireValue[] tx; // length 8, null when unwired
        public final Runnable onPeerChanged;

        public ConduitEntry(String nodeId, String busId, Vec3d pos, double radius, WireValue[] tx, Runnable onPeerChanged) {
            this.nodeId = nodeId;
            this.busId = normalizeKey(busId);
            this.pos = pos;
            this.radius = clampRadius(radius);
            this.tx = new WireValue[CONDUIT_CHANNELS];
            if (tx != null) {
                System.arraycopy(tx, 0, this.tx, 0, Math.min(tx.length, CONDUIT_CHANNELS));
            }
            this.onPeerChanged = onPeerChanged;
        }
    }

    public record ConduitSample(int linkedPeers, WireValue[] rx) {}

    public static void upsertConduit(String dimId, ConduitEntry entry) {
        if (dimId == null || entry == null || entry.nodeId == null) return;
        Map<String, ConduitEntry> map = CONDUITS_BY_DIM.computeIfAbsent(dimId, k -> new HashMap<>());
        ConduitEntry prev = map.put(entry.nodeId, entry);
        notifyConduitPeers(map, entry, prev);
    }

    public static void removeConduit(String dimId, String nodeId) {
        if (dimId == null || nodeId == null) return;
        Map<String, ConduitEntry> map = CONDUITS_BY_DIM.get(dimId);
        if (map == null) return;
        ConduitEntry removed = map.remove(nodeId);
        if (removed != null) {
            notifyConduitPeers(map, removed, null);
        }
        if (map.isEmpty()) {
            CONDUITS_BY_DIM.remove(dimId);
        }
    }

    public static ConduitSample sampleConduit(String dimId, String selfNodeId, String busId, Vec3d pos, double radius) {
        WireValue[] rx = new WireValue[CONDUIT_CHANNELS];
        for (int i = 0; i < CONDUIT_CHANNELS; i++) {
            rx[i] = WireValue.ZERO;
        }
        String key = normalizeKey(busId);
        if (dimId == null || key.isEmpty()) {
            return new ConduitSample(0, rx);
        }
        Map<String, ConduitEntry> map = CONDUITS_BY_DIM.get(dimId);
        if (map == null || map.isEmpty()) {
            return new ConduitSample(0, rx);
        }
        double r = clampRadius(radius);
        int peers = 0;
        for (ConduitEntry other : map.values()) {
            if (other.nodeId.equals(selfNodeId) || !other.busId.equals(key)) {
                continue;
            }
            double maxDist = Math.min(r, other.radius);
            if (pos.distanceTo(other.pos) <= maxDist + 1e-6) {
                peers++;
                for (int i = 0; i < CONDUIT_CHANNELS; i++) {
                    if (other.tx[i] != null) {
                        rx[i] = other.tx[i];
                    }
                }
            }
        }
        return new ConduitSample(peers, rx);
    }

    private static void notifyConduitPeers(Map<String, ConduitEntry> map, ConduitEntry changed, ConduitEntry prev) {
        List<Runnable> callbacks = new ArrayList<>();
        for (ConduitEntry peer : map.values()) {
            if (peer.nodeId.equals(changed.nodeId)) continue;
            boolean matchesNew = !changed.busId.isEmpty() && changed.busId.equals(peer.busId)
                    && changed.pos.distanceTo(peer.pos) <= Math.min(changed.radius, peer.radius) + 1e-6;
            boolean matchesOld = prev != null && !prev.busId.isEmpty() && prev.busId.equals(peer.busId)
                    && prev.pos.distanceTo(peer.pos) <= Math.min(prev.radius, peer.radius) + 1e-6;
            if ((matchesNew || matchesOld) && peer.onPeerChanged != null) {
                callbacks.add(peer.onPeerChanged);
            }
        }
        for (Runnable cb : callbacks) {
            cb.run();
        }
    }

    // ---- 2. Local Batch Reader Aggregation ----

    public static final class BatchEntry {
        public final String nodeId;
        public final String groupName;
        public final Vec3d pos;
        public final double radius;
        public final boolean contributesValue;
        public final double value;
        public final Runnable onGroupChanged;

        public BatchEntry(
                String nodeId,
                String groupName,
                Vec3d pos,
                double radius,
                boolean contributesValue,
                double value,
                Runnable onGroupChanged
        ) {
            this.nodeId = nodeId;
            this.groupName = normalizeKey(groupName);
            this.pos = pos;
            this.radius = clampRadius(radius);
            this.contributesValue = contributesValue;
            this.value = Double.isFinite(value) ? value : 0.0;
            this.onGroupChanged = onGroupChanged;
        }
    }

    public record BatchStats(double sum, double avg, double min, double max, int count) {
        public static final BatchStats EMPTY = new BatchStats(0.0, 0.0, 0.0, 0.0, 0);
    }

    public static void upsertBatchMember(String dimId, BatchEntry entry) {
        if (dimId == null || entry == null || entry.nodeId == null) return;
        Map<String, BatchEntry> map = BATCH_BY_DIM.computeIfAbsent(dimId, k -> new HashMap<>());
        BatchEntry prev = map.put(entry.nodeId, entry);
        boolean valueChanged = prev == null
                || !Objects.equals(prev.groupName, entry.groupName)
                || prev.contributesValue != entry.contributesValue
                || Math.abs(prev.value - entry.value) > 1e-9;
        if (valueChanged) {
            notifyBatchPeers(map, entry, prev);
        }
    }

    public static void removeBatchMember(String dimId, String nodeId) {
        if (dimId == null || nodeId == null) return;
        Map<String, BatchEntry> map = BATCH_BY_DIM.get(dimId);
        if (map == null) return;
        BatchEntry removed = map.remove(nodeId);
        if (removed != null) {
            notifyBatchPeers(map, removed, null);
        }
        if (map.isEmpty()) {
            BATCH_BY_DIM.remove(dimId);
        }
    }

    public static BatchStats aggregateBatch(String dimId, String groupName, Vec3d origin, double radius) {
        String key = normalizeKey(groupName);
        if (dimId == null || key.isEmpty()) {
            return BatchStats.EMPTY;
        }
        Map<String, BatchEntry> map = BATCH_BY_DIM.get(dimId);
        if (map == null || map.isEmpty()) {
            return BatchStats.EMPTY;
        }
        double r = clampRadius(radius);
        double sum = 0.0;
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        int count = 0;

        for (BatchEntry e : map.values()) {
            if (!e.contributesValue || !e.groupName.equals(key)) {
                continue;
            }
            if (origin.distanceTo(e.pos) <= Math.min(r, e.radius) + 1e-6) {
                sum += e.value;
                if (e.value < min) min = e.value;
                if (e.value > max) max = e.value;
                count++;
            }
        }
        if (count == 0) {
            return BatchStats.EMPTY;
        }
        return new BatchStats(sum, sum / count, min, max, count);
    }

    private static void notifyBatchPeers(Map<String, BatchEntry> map, BatchEntry changed, BatchEntry prev) {
        List<Runnable> callbacks = new ArrayList<>();
        for (BatchEntry peer : map.values()) {
            if (peer.nodeId.equals(changed.nodeId)) continue;
            boolean matchNew = !changed.groupName.isEmpty() && changed.groupName.equals(peer.groupName);
            boolean matchOld = prev != null && !prev.groupName.isEmpty() && prev.groupName.equals(peer.groupName);
            if ((matchNew || matchOld) && peer.onGroupChanged != null) {
                callbacks.add(peer.onGroupChanged);
            }
        }
        for (Runnable cb : callbacks) {
            cb.run();
        }
    }

    // ---- 3. Action Group Broadcaster ----

    public static final class ActionEntry {
        public final String nodeId;
        public final String groupName;
        public final Vec3d pos;
        public final double radius;
        public final boolean broadcasting;
        public final WireValue commandValue;
        public final Runnable onGroupChanged;

        public ActionEntry(
                String nodeId,
                String groupName,
                Vec3d pos,
                double radius,
                boolean broadcasting,
                WireValue commandValue,
                Runnable onGroupChanged
        ) {
            this.nodeId = nodeId;
            this.groupName = normalizeKey(groupName);
            this.pos = pos;
            this.radius = clampRadius(radius);
            this.broadcasting = broadcasting;
            this.commandValue = commandValue != null ? commandValue : WireValue.ZERO;
            this.onGroupChanged = onGroupChanged;
        }
    }

    public record ActionSample(WireValue value, int memberCount, boolean active) {}

    public static void upsertActionMember(String dimId, ActionEntry entry) {
        if (dimId == null || entry == null || entry.nodeId == null) return;
        Map<String, ActionEntry> map = ACTION_BY_DIM.computeIfAbsent(dimId, k -> new HashMap<>());
        ActionEntry prev = map.put(entry.nodeId, entry);
        boolean changed = prev == null
                || !Objects.equals(prev.groupName, entry.groupName)
                || prev.broadcasting != entry.broadcasting
                || !Objects.equals(prev.commandValue, entry.commandValue);
        if (changed) {
            notifyActionPeers(map, entry, prev);
        }
    }

    public static void removeActionMember(String dimId, String nodeId) {
        if (dimId == null || nodeId == null) return;
        Map<String, ActionEntry> map = ACTION_BY_DIM.get(dimId);
        if (map == null) return;
        ActionEntry removed = map.remove(nodeId);
        if (removed != null) {
            notifyActionPeers(map, removed, null);
        }
        if (map.isEmpty()) {
            ACTION_BY_DIM.remove(dimId);
        }
    }

    public static ActionSample sampleActionGroup(String dimId, String groupName, Vec3d origin, double radius) {
        String key = normalizeKey(groupName);
        if (dimId == null || key.isEmpty()) {
            return new ActionSample(WireValue.ZERO, 0, false);
        }
        Map<String, ActionEntry> map = ACTION_BY_DIM.get(dimId);
        if (map == null || map.isEmpty()) {
            return new ActionSample(WireValue.ZERO, 0, false);
        }
        double r = clampRadius(radius);
        int members = 0;
        boolean foundBroadcast = false;
        WireValue latest = WireValue.ZERO;
        for (ActionEntry e : map.values()) {
            if (!e.groupName.equals(key)) continue;
            if (origin.distanceTo(e.pos) <= Math.min(r, e.radius) + 1e-6) {
                members++;
                if (e.broadcasting) {
                    latest = e.commandValue;
                    foundBroadcast = true;
                }
            }
        }
        return new ActionSample(latest, members, foundBroadcast);
    }

    private static void notifyActionPeers(Map<String, ActionEntry> map, ActionEntry changed, ActionEntry prev) {
        List<Runnable> callbacks = new ArrayList<>();
        for (ActionEntry peer : map.values()) {
            if (peer.nodeId.equals(changed.nodeId)) continue;
            boolean matchNew = !changed.groupName.isEmpty() && changed.groupName.equals(peer.groupName);
            boolean matchOld = prev != null && !prev.groupName.isEmpty() && prev.groupName.equals(peer.groupName);
            if ((matchNew || matchOld) && peer.onGroupChanged != null) {
                callbacks.add(peer.onGroupChanged);
            }
        }
        for (Runnable cb : callbacks) {
            cb.run();
        }
    }
}
