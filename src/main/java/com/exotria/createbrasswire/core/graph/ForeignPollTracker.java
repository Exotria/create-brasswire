package com.exotria.createbrasswire.core.graph;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pure-Java subscription-driven polling tracker for passive foreign {@code IWireNode} blocks
 * (Vanilla redstone controls, FE/Fluid/Item capability holders, etc.).
 *
 * <p>Unwired foreign blocks consume <b>0</b> CPU cost and never enter the scheduler. Only while
 * at least one active wire subscribes to a foreign source does it enter the dedicated
 * {@link StaggeredPollScheduler}, caching last-polled output port values and notifying the graph
 * strictly on delta (or when the block loads, disappears, or transitions to a native node).
 */
public final class ForeignPollTracker {

    /** Lazy 1 Hz check while a subscribed loaded coordinate has no resolved block yet (e.g. Schematicannon print). */
    public static final int UNRESOLVED_GRACE_POLL_TICKS = 20;

    /** Runtime bridge supplied by {@code LevelWireGraphHost} (or pure-Java mocks in unit tests). */
    public interface ForeignNodeAccess {
        boolean isPositionLoaded(GridPos pos);

        /** True when {@code pos} hosts a native event-driven Brasswire block (never polled here). */
        boolean isNativeEventDrivenNode(GridPos pos);

        /** Positive tick interval for passive foreign capability nodes, or {@code 0} if absent. */
        int getPassivePollIntervalTicks(GridPos pos);

        /** Resolves the {@link WireNode} at {@code addr}, or {@code null} if unavailable. */
        WireNode getForeignNode(NodeAddr addr);

        /** Notifies the wire graph that a passive foreign source changed, loaded, or disappeared. */
        void onForeignOutputsChanged(NodeAddr addr);
    }

    private final StaggeredPollScheduler scheduler = new StaggeredPollScheduler();
    private final Map<GridPos, Set<NodeAddr>> subscribedSlotsByPos = new LinkedHashMap<>();
    private final Map<NodeAddr, Map<String, WireValue>> lastPolledOutputs = new HashMap<>();
    private final Map<Long, Set<GridPos>> deferredUnloadedByChunk = new HashMap<>();

    public void onSourceSubscriptionChanged(NodeAddr sourceAddr, boolean hasSubscribers, ForeignNodeAccess access) {
        if (sourceAddr == null || access == null) {
            return;
        }
        GridPos pos = sourceAddr.pos();
        if (hasSubscribers) {
            subscribedSlotsByPos.computeIfAbsent(pos, ignored -> new LinkedHashSet<>()).add(sourceAddr);
            if (!access.isPositionLoaded(pos)) {
                scheduler.unregisterPoll(pos);
                deferredUnloadedByChunk.computeIfAbsent(pos.chunkKey(), ignored -> new LinkedHashSet<>()).add(pos);
                return;
            }
            removeDeferredUnloaded(pos);
            if (access.isNativeEventDrivenNode(pos)) {
                scheduler.unregisterPoll(pos);
                lastPolledOutputs.remove(sourceAddr);
                return;
            }
            int interval = access.getPassivePollIntervalTicks(pos);
            if (interval > 0) {
                if (scheduler.getPollInterval(pos) != interval) {
                    scheduler.registerPoll(pos, interval);
                }
                WireNode node = access.getForeignNode(sourceAddr);
                if (node != null) {
                    lastPolledOutputs.put(sourceAddr, snapshotOutputs(node));
                }
            } else {
                if (scheduler.getPollInterval(pos) != UNRESOLVED_GRACE_POLL_TICKS) {
                    scheduler.registerPoll(pos, UNRESOLVED_GRACE_POLL_TICKS);
                }
            }
        } else {
            lastPolledOutputs.remove(sourceAddr);
            Set<NodeAddr> slots = subscribedSlotsByPos.get(pos);
            if (slots != null) {
                slots.remove(sourceAddr);
                if (slots.isEmpty()) {
                    subscribedSlotsByPos.remove(pos);
                    scheduler.unregisterPoll(pos);
                    removeDeferredUnloaded(pos);
                }
            }
        }
    }

    /** Wakes any subscribed foreign blocks sitting inside a newly loaded chunk key ({@link GridPos#packChunkKey}). */
    public void onChunkLoaded(long chunkKey, ForeignNodeAccess access) {
        Set<GridPos> waiting = deferredUnloadedByChunk.remove(chunkKey);
        if (waiting == null || waiting.isEmpty()) {
            return;
        }
        for (GridPos pos : waiting) {
            Set<NodeAddr> addrs = subscribedSlotsByPos.get(pos);
            if (addrs == null || addrs.isEmpty()) {
                continue;
            }
            if (!access.isPositionLoaded(pos)) {
                deferredUnloadedByChunk.computeIfAbsent(chunkKey, ignored -> new LinkedHashSet<>()).add(pos);
                continue;
            }
            if (access.isNativeEventDrivenNode(pos)) {
                scheduler.unregisterPoll(pos);
                for (NodeAddr a : addrs) {
                    lastPolledOutputs.remove(a);
                }
                continue;
            }
            int interval = access.getPassivePollIntervalTicks(pos);
            if (interval > 0) {
                if (scheduler.getPollInterval(pos) != interval) {
                    scheduler.registerPoll(pos, interval);
                }
                for (NodeAddr addr : new ArrayList<>(addrs)) {
                    WireNode node = access.getForeignNode(addr);
                    if (node != null) {
                        sampleAndDetectDelta(addr, node);
                    }
                    // Always notify on chunk reload so cross-chunk subscribers refresh cached inputs
                    access.onForeignOutputsChanged(addr);
                }
            } else {
                if (scheduler.getPollInterval(pos) != UNRESOLVED_GRACE_POLL_TICKS) {
                    scheduler.registerPoll(pos, UNRESOLVED_GRACE_POLL_TICKS);
                }
            }
        }
    }

    /** Polls all due passive foreign sources for {@code currentTick}, firing notifications strictly on delta. */
    public int tick(long currentTick, ForeignNodeAccess access) {
        if (scheduler.getRegisteredPollCount() == 0) {
            return 0;
        }
        return scheduler.collectDuePolls(currentTick, pos -> {
            Set<NodeAddr> addrs = subscribedSlotsByPos.get(pos);
            if (addrs == null || addrs.isEmpty()) {
                scheduler.unregisterPoll(pos);
                return;
            }
            if (!access.isPositionLoaded(pos)) {
                scheduler.unregisterPoll(pos);
                deferredUnloadedByChunk.computeIfAbsent(pos.chunkKey(), ignored -> new LinkedHashSet<>()).add(pos);
                return;
            }
            if (access.isNativeEventDrivenNode(pos)) {
                scheduler.unregisterPoll(pos);
                for (NodeAddr a : addrs) {
                    lastPolledOutputs.remove(a);
                }
                return;
            }
            int interval = access.getPassivePollIntervalTicks(pos);
            if (interval <= 0) {
                for (NodeAddr addr : new ArrayList<>(addrs)) {
                    if (lastPolledOutputs.remove(addr) != null) {
                        // Previously active foreign block disappeared or lost capability: wake receivers to prune
                        access.onForeignOutputsChanged(addr);
                    }
                }
                if (subscribedSlotsByPos.containsKey(pos)
                        && scheduler.getPollInterval(pos) != UNRESOLVED_GRACE_POLL_TICKS) {
                    scheduler.registerPoll(pos, UNRESOLVED_GRACE_POLL_TICKS);
                }
                return;
            }
            if (scheduler.getPollInterval(pos) != interval) {
                scheduler.registerPoll(pos, interval);
            }
            for (NodeAddr addr : new ArrayList<>(addrs)) {
                WireNode node = access.getForeignNode(addr);
                if (node == null) {
                    if (lastPolledOutputs.remove(addr) != null) {
                        access.onForeignOutputsChanged(addr);
                    }
                } else if (sampleAndDetectDelta(addr, node)) {
                    access.onForeignOutputsChanged(addr);
                }
            }
        });
    }

    private boolean sampleAndDetectDelta(NodeAddr addr, WireNode node) {
        Map<String, WireValue> current = snapshotOutputs(node);
        Map<String, WireValue> prev = lastPolledOutputs.put(addr, current);
        return prev == null || !Objects.equals(prev, current);
    }

    private static Map<String, WireValue> snapshotOutputs(WireNode node) {
        Map<String, WireValue> snap = new HashMap<>();
        for (PortSpec spec : node.getPorts()) {
            if (spec.direction() == PortDirection.OUTPUT) {
                WireValue v = node.getOutputValue(spec.id());
                snap.put(spec.id(), v != null ? v : spec.defaultValue());
            }
        }
        return snap;
    }

    private void removeDeferredUnloaded(GridPos pos) {
        long chunkKey = pos.chunkKey();
        Set<GridPos> set = deferredUnloadedByChunk.get(chunkKey);
        if (set != null) {
            set.remove(pos);
            if (set.isEmpty()) {
                deferredUnloadedByChunk.remove(chunkKey);
            }
        }
    }

    public int getActivePolledPositionCount() {
        return scheduler.getRegisteredPollCount();
    }

    public int getDeferredChunkCount() {
        return deferredUnloadedByChunk.size();
    }

    public boolean isPolling(GridPos pos) {
        return scheduler.isPolling(pos);
    }
}
