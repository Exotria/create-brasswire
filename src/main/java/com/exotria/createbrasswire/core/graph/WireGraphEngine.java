package com.exotria.createbrasswire.core.graph;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Event-driven dirty-queue wire propagation engine supporting both single-node blocks and
 * multi-slot surface blocks via {@link NodeAddr}.
 *
 * <p>Acyclic paths evaluate in deterministic topological order (computed lazily via iterative
 * Tarjan SCC condensation only when graph wiring mutates), while feedback loops defer
 * cycle-closing edges by exactly 1 tick.
 */
public final class WireGraphEngine {

    public record SubscriberRef(NodeAddr receiverAddr, String inputPortId, String sourcePortId) {}

    private record QueuedNode(NodeAddr addr, int rank) implements Comparable<QueuedNode> {
        @Override
        public int compareTo(QueuedNode other) {
            int c = Integer.compare(this.rank, other.rank);
            return c != 0 ? c : compareNodeAddr(this.addr, other.addr);
        }
    }

    private static final class ScopeThrottleState {
        int consecutiveBudgetHits;
        long throttledUntilTick = Long.MIN_VALUE;
    }

    private final WireGraphHost host;
    private final Supplier<WireGraphConfig> configSupplier;

    private final Map<NodeAddr, Set<SubscriberRef>> reverseIndex = new HashMap<>();
    private final Map<NodeAddr, List<NodeAddr>> registeredSourcesByReceiver = new HashMap<>();

    // Cached deterministic topological rank per registered node; rebuilt lazily on graph mutation.
    private final Map<NodeAddr, Integer> topoRanks = new HashMap<>();
    private boolean topologyDirty = false;

    private final LinkedHashSet<NodeAddr> pendingDirty = new LinkedHashSet<>();
    private PriorityQueue<QueuedNode> activeTickQueue = null;
    private final Set<NodeAddr> activeQueuedSet = new HashSet<>();

    private final LinkedHashSet<NodeAddr> nextTickQueue = new LinkedHashSet<>();
    private final Set<NodeAddr> evaluatedThisTick = new HashSet<>();
    private final Set<NodeAddr> deferredCycleNodes = new HashSet<>();

    /** Default grace window (30s) during which newly loaded Schematicannon layers hold wires waiting for unprinted partners. */
    public static final long PENDING_PRUNE_GRACE_TICKS = 600L;

    private record GraceWindow(long startTick, long untilTick) {}

    private final Map<Long, ScopeThrottleState> scopeThrottles = new HashMap<>();
    private final Map<NodeAddr, GraceWindow> pendingGraceWindows = new HashMap<>();
    private final Map<NodeAddr, Long> explicitlyRemovedAtTick = new HashMap<>();

    /** Transient Signal Overrides ("Force Value") for safe bench-testing without unplugging sensors. */
    private record PortOverrideKey(NodeAddr addr, String portId) {}
    private final Map<PortOverrideKey, WireValue> forcedOutputs = new HashMap<>();

    private List<NodeAddr> sweepSnapshot = null;
    private int sweepIndex = 0;
    private boolean suppressSubscriptionCallbacks = false;

    public WireGraphEngine(WireGraphHost host, Supplier<WireGraphConfig> configSupplier) {
        this.host = host;
        this.configSupplier = configSupplier;
    }

    public WireGraphEngine(WireGraphHost host, WireGraphConfig config) {
        this(host, () -> config);
    }

    private static int compareNodeAddr(NodeAddr a, NodeAddr b) {
        int c = Integer.compare(a.pos().x(), b.pos().x());
        if (c != 0) return c;
        c = Integer.compare(a.pos().y(), b.pos().y());
        if (c != 0) return c;
        c = Integer.compare(a.pos().z(), b.pos().z());
        if (c != 0) return c;
        return Integer.compare(a.slot(), b.slot());
    }

    private int rankOf(NodeAddr addr) {
        return topoRanks.getOrDefault(addr, -1);
    }

    public void registerNode(GridPos receiverPos, WireNode node) {
        registerNode(NodeAddr.of(receiverPos), node);
    }

    /**
     * Registers or refreshes a receiving node's outgoing subscriptions in the ephemeral reverse index.
     */
    public void registerNode(NodeAddr receiverAddr, WireNode node) {
        Set<NodeAddr> prevSourcesSnapshot = null;
        List<NodeAddr> prevList = registeredSourcesByReceiver.get(receiverAddr);
        if (prevList != null && !prevList.isEmpty()) {
            prevSourcesSnapshot = new HashSet<>();
            for (NodeAddr prevSrc : prevList) {
                if (reverseIndex.containsKey(prevSrc)) {
                    prevSourcesSnapshot.add(prevSrc);
                }
            }
        }
        unregisterReceiverSubscriptions(receiverAddr, false);
        explicitlyRemovedAtTick.remove(receiverAddr);
        topologyDirty = true;
        if (node != null) {
            Map<String, WireConnection> connections = node.getInputConnections();
            if (!connections.isEmpty()) {
                List<NodeAddr> sources = new ArrayList<>(connections.size());
                List<NodeAddr> newlySubscribed = null;
                for (Map.Entry<String, WireConnection> entry : connections.entrySet()) {
                    String inputPortId = entry.getKey();
                    WireConnection conn = entry.getValue();
                    NodeAddr sourceAddr = conn.resolveSourceAddr(receiverAddr.pos());
                    sources.add(sourceAddr);
                    Set<SubscriberRef> existing = reverseIndex.get(sourceAddr);
                    boolean wasEmpty = (existing == null || existing.isEmpty());
                    if (existing == null) {
                        existing = new LinkedHashSet<>();
                        reverseIndex.put(sourceAddr, existing);
                    }
                    existing.add(new SubscriberRef(receiverAddr, inputPortId, conn.sourcePort()));
                    boolean wasPrev = prevSourcesSnapshot != null && prevSourcesSnapshot.contains(sourceAddr);
                    if (wasEmpty && !wasPrev && !suppressSubscriptionCallbacks) {
                        if (newlySubscribed == null) {
                            newlySubscribed = new ArrayList<>();
                        }
                        newlySubscribed.add(sourceAddr);
                    }
                }
                registeredSourcesByReceiver.put(receiverAddr, sources);
                if (newlySubscribed != null) {
                    for (NodeAddr src : newlySubscribed) {
                        host.onSourceSubscriptionChanged(src, true);
                    }
                }
            }
        }
        if (prevSourcesSnapshot != null && !suppressSubscriptionCallbacks) {
            for (NodeAddr oldSrc : prevSourcesSnapshot) {
                if (!reverseIndex.containsKey(oldSrc)) {
                    host.onSourceSubscriptionChanged(oldSrc, false);
                }
            }
        }
    }

    public void registerNodeWithGrace(GridPos receiverPos, WireNode node) {
        registerNodeWithGrace(NodeAddr.of(receiverPos), node, PENDING_PRUNE_GRACE_TICKS);
    }

    public void registerNodeWithGrace(NodeAddr receiverAddr, WireNode node) {
        registerNodeWithGrace(receiverAddr, node, PENDING_PRUNE_GRACE_TICKS);
    }

    /**
     * Registers a newly loaded/printed node with a pending-connection grace buffer so layer-by-layer
     * Schematicannon printing never prematurely prunes wires whose partner blocks haven't been
     * placed yet. Once a waiting partner loads, {@code reverseIndex} wakes this receiver immediately.
     */
    public void registerNodeWithGrace(NodeAddr receiverAddr, WireNode node, long graceTicks) {
        registerNode(receiverAddr, node);
        if (node != null && !node.getInputConnections().isEmpty() && graceTicks > 0L) {
            long now = host.getCurrentTick();
            pendingGraceWindows.put(receiverAddr, new GraceWindow(now, now + graceTicks));
        }
    }

    public void unregisterNode(GridPos pos) {
        unregisterNode(NodeAddr.of(pos));
    }

    /**
     * Removes a node permanently from the graph (called on block break / removal) and immediately
     * marks loaded downstream subscribers dirty so broken wires are pruned.
     */
    public void unregisterNode(NodeAddr addr) {
        unregisterReceiverSubscriptions(addr, true);
        clearAllOverridesForNode(addr);
        pendingGraceWindows.remove(addr);
        if (pendingGraceWindows.isEmpty()) {
            explicitlyRemovedAtTick.clear();
        } else {
            explicitlyRemovedAtTick.put(addr, host.getCurrentTick());
        }
        topologyDirty = true;
        Set<SubscriberRef> subs = reverseIndex.get(addr);
        if (subs != null) {
            for (SubscriberRef ref : new ArrayList<>(subs)) {
                if (host.isPositionLoaded(ref.receiverAddr().pos())) {
                    scheduleDirty(ref.receiverAddr());
                }
            }
        }
    }

    public void unloadNode(GridPos pos) {
        unloadNode(NodeAddr.of(pos));
    }

    /**
     * Detaches a node whose chunk is unloading (distinct from permanent block removal).
     *
     * <p>Clears the unloading node's own outgoing receiver subscriptions, leaves downstream
     * {@code reverseIndex} entries intact so reload immediately wakes subscribers, and defers
     * downstream re-evaluation to {@code nextTickQueue} (when {@code isPositionLoaded} is guaranteed
     * {@code false}) so cross-chunk wires are never falsely pruned on the unload tick.
     */
    public void unloadNode(NodeAddr addr) {
        unregisterReceiverSubscriptions(addr, true);
        pendingGraceWindows.remove(addr);
        if (pendingGraceWindows.isEmpty()) {
            explicitlyRemovedAtTick.clear();
        }
        topologyDirty = true;
        Set<SubscriberRef> subs = reverseIndex.get(addr);
        if (subs != null) {
            for (SubscriberRef ref : new ArrayList<>(subs)) {
                if (host.isPositionLoaded(ref.receiverAddr().pos())) {
                    scheduleNextTick(ref.receiverAddr());
                }
            }
        }
    }

    /**
     * Convenience single-block overload of {@link #notifyBlocksMoved(Map)}.
     */
    public int notifyBlockMoved(GridPos oldPos, GridPos newPos) {
        if (oldPos == null || newPos == null || oldPos.equals(newPos)) {
            return 0;
        }
        return notifyBlocksMoved(Collections.singletonMap(oldPos, newPos));
    }

    /**
     * Updates relative wire offsets and rebuilds reverse-index subscriptions after one or more
     * blocks have been moved externally (e.g., Cutaway or piston/block-mover integrations).
     *
     * <p>Handles all three move topologies atomically without needing a global UUID registry:
     * <ol>
     *   <li><b>Co-moved pair (same delta):</b> Relative {@code sourceOffset} stays unchanged; node
     *       is re-registered at its new position.</li>
     *   <li><b>Moved receiver (source stayed put or moved differently):</b> Shifts receiver's
     *       {@code sourceOffset} to {@code finalSourcePos - newReceiverPos}.</li>
     *   <li><b>Moved source (loaded receiver stayed put):</b> Finds every loaded reverse-index
     *       subscriber pointing at any slot of {@code oldPos} and shifts its {@code sourceOffset}
     *       to {@code newSourcePos - receiverPos}.</li>
     * </ol>
     *
     * <p>Over-stretched wires are <b>never</b> auto-snapped here; they remain attached and evaluate
     * as inactive (rendered red) until the blocks move back within {@code maxLocalWireLength}.
     *
     * @return number of wire connections whose offsets were rewritten
     */
    public int notifyBlocksMoved(Map<GridPos, GridPos> movedPositions) {
        if (movedPositions == null || movedPositions.isEmpty()) {
            return 0;
        }

        // Filter out no-op entries
        Map<GridPos, GridPos> moves = new HashMap<>();
        for (Map.Entry<GridPos, GridPos> e : movedPositions.entrySet()) {
            if (e.getKey() != null && e.getValue() != null && !e.getKey().equals(e.getValue())) {
                moves.put(e.getKey(), e.getValue());
            }
        }
        if (moves.isEmpty()) {
            return 0;
        }

        // 1. Snapshot all loaded external subscribers pointing at any slot of any oldPos
        //    BEFORE we mutate reverseIndex.
        Set<NodeAddr> beforeSubscribed = new HashSet<>(reverseIndex.keySet());
        boolean prevSuppress = suppressSubscriptionCallbacks;
        suppressSubscriptionCallbacks = true;
        int rewritten = 0;
        Set<NodeAddr> toReeval = new LinkedHashSet<>();
        try {
            record ExternalSubUpdate(NodeAddr receiverAddr, String inputPortId, GridPos newSourcePos) {}
            List<ExternalSubUpdate> externalUpdates = new ArrayList<>();
            List<NodeAddr> oldSourceAddrsToClear = new ArrayList<>();

            for (Map.Entry<NodeAddr, Set<SubscriberRef>> entry : new ArrayList<>(reverseIndex.entrySet())) {
                NodeAddr srcAddr = entry.getKey();
                GridPos newSrcPos = moves.get(srcAddr.pos());
                if (newSrcPos == null) {
                    continue;
                }
                oldSourceAddrsToClear.add(srcAddr);
                for (SubscriberRef ref : new ArrayList<>(entry.getValue())) {
                    GridPos recvPos = ref.receiverAddr().pos();
                    // Receivers that also moved are handled cleanly in step 3 below
                    if (!moves.containsKey(recvPos) && host.isPositionLoaded(recvPos)) {
                        externalUpdates.add(new ExternalSubUpdate(ref.receiverAddr(), ref.inputPortId(), newSrcPos));
                    }
                }
            }

            // 2. Clear old reverse-index entries & receiver registrations for every moved oldPos
            for (NodeAddr oldSrc : oldSourceAddrsToClear) {
                reverseIndex.remove(oldSrc);
            }
            List<NodeAddr> oldReceiversToUnregister = new ArrayList<>();
            for (NodeAddr regRecv : registeredSourcesByReceiver.keySet()) {
                if (moves.containsKey(regRecv.pos())) {
                    oldReceiversToUnregister.add(regRecv);
                }
            }
            for (NodeAddr oldRecv : oldReceiversToUnregister) {
                unregisterReceiverSubscriptions(oldRecv, false);
                pendingGraceWindows.remove(oldRecv);
            }
            if (pendingGraceWindows.isEmpty()) {
                explicitlyRemovedAtTick.clear();
            }

            // 3. Rewrite outgoing connections on every moved block (at its new position) and re-register
            for (Map.Entry<GridPos, GridPos> e : moves.entrySet()) {
                GridPos oldPos = e.getKey();
                GridPos newPos = e.getValue();
                if (!host.isPositionLoaded(newPos)) {
                    continue;
                }
                int slotCount = Math.max(1, host.getSlotCount(newPos));
                for (int slot = 0; slot < slotCount; slot++) {
                    NodeAddr newAddr = NodeAddr.of(newPos, slot);
                    WireNode node = host.getNode(newAddr);
                    if (node == null) {
                        continue;
                    }
                    Map<String, WireConnection> conns = new HashMap<>(node.getInputConnections());
                    for (Map.Entry<String, WireConnection> ce : conns.entrySet()) {
                        String inPort = ce.getKey();
                        WireConnection conn = ce.getValue();
                        GridPos oldSourcePos = conn.resolveSourcePos(oldPos);
                        GridPos finalSourcePos = moves.getOrDefault(oldSourcePos, oldSourcePos);
                        GridPos newOffset = finalSourcePos.subtract(newPos);
                        if (conn.linkMode() == com.exotria.createbrasswire.core.port.WireLinkMode.CROSS_FRAME) {
                            if (!newOffset.equals(conn.sourceOffset()) || !finalSourcePos.equals(conn.absoluteSourcePos())) {
                                host.updateConnection(newAddr, inPort, conn.withCrossFramePositions(newOffset, finalSourcePos));
                                rewritten++;
                            }
                        } else if (!newOffset.equals(conn.sourceOffset())) {
                            host.updateConnection(newAddr, inPort, conn.withSourceOffset(newOffset));
                            rewritten++;
                        }
                    }
                    registerNode(newAddr, node);
                    toReeval.add(newAddr);
                }
            }

            // 4. Rewrite stationary loaded subscribers that pointed at any moved source block
            Set<NodeAddr> updatedExternalReceivers = new LinkedHashSet<>();
            for (ExternalSubUpdate upd : externalUpdates) {
                WireNode recvNode = host.getNode(upd.receiverAddr());
                if (recvNode == null) {
                    continue;
                }
                WireConnection conn = recvNode.getInputConnections().get(upd.inputPortId());
                if (conn == null) {
                    continue;
                }
                GridPos newOffset = upd.newSourcePos().subtract(upd.receiverAddr().pos());
                if (conn.linkMode() == com.exotria.createbrasswire.core.port.WireLinkMode.CROSS_FRAME) {
                    if (!newOffset.equals(conn.sourceOffset()) || !upd.newSourcePos().equals(conn.absoluteSourcePos())) {
                        host.updateConnection(upd.receiverAddr(), upd.inputPortId(),
                                conn.withCrossFramePositions(newOffset, upd.newSourcePos()));
                        rewritten++;
                    }
                } else if (!newOffset.equals(conn.sourceOffset())) {
                    host.updateConnection(upd.receiverAddr(), upd.inputPortId(), conn.withSourceOffset(newOffset));
                    rewritten++;
                }
                updatedExternalReceivers.add(upd.receiverAddr());
            }
            for (NodeAddr extRecv : updatedExternalReceivers) {
                WireNode recvNode = host.getNode(extRecv);
                if (recvNode != null) {
                    registerNode(extRecv, recvNode);
                    toReeval.add(extRecv);
                }
            }
        } finally {
            suppressSubscriptionCallbacks = prevSuppress;
        }

        if (!suppressSubscriptionCallbacks) {
            for (NodeAddr oldSrc : beforeSubscribed) {
                if (!reverseIndex.containsKey(oldSrc)) {
                    host.onSourceSubscriptionChanged(oldSrc, false);
                }
            }
            for (NodeAddr newSrc : new ArrayList<>(reverseIndex.keySet())) {
                if (!beforeSubscribed.contains(newSrc)) {
                    host.onSourceSubscriptionChanged(newSrc, true);
                }
            }
        }

        topologyDirty = true;
        for (NodeAddr addr : toReeval) {
            scheduleDirty(addr);
        }
        return rewritten;
    }

    private void unregisterReceiverSubscriptions(NodeAddr receiverAddr, boolean notify) {
        List<NodeAddr> prevSources = registeredSourcesByReceiver.remove(receiverAddr);
        if (prevSources == null) {
            return;
        }
        List<NodeAddr> emptied = null;
        for (NodeAddr src : prevSources) {
            Set<SubscriberRef> subs = reverseIndex.get(src);
            if (subs != null) {
                subs.removeIf(ref -> ref.receiverAddr().equals(receiverAddr));
                if (subs.isEmpty()) {
                    reverseIndex.remove(src);
                    if (notify && !suppressSubscriptionCallbacks) {
                        if (emptied == null) {
                            emptied = new ArrayList<>();
                        }
                        emptied.add(src);
                    }
                }
            }
        }
        if (emptied != null) {
            for (NodeAddr src : emptied) {
                host.onSourceSubscriptionChanged(src, false);
            }
        }
    }

    public boolean canAddSubscriber(GridPos sourcePos, String sourcePort, GridPos receiverPos, String inputPortId) {
        return canAddSubscriber(NodeAddr.of(sourcePos), sourcePort, NodeAddr.of(receiverPos), inputPortId);
    }

    /**
     * Checks whether adding another subscriber to {@code (sourceAddr, sourcePort)} respects the configured fan-out cap.
     */
    public boolean canAddSubscriber(NodeAddr sourceAddr, String sourcePort, NodeAddr receiverAddr, String inputPortId) {
        WireGraphConfig cfg = configSupplier.get();
        Set<SubscriberRef> subs = reverseIndex.get(sourceAddr);
        if (subs == null) {
            return true;
        }
        int count = 0;
        for (SubscriberRef ref : subs) {
            if (ref.sourcePortId().equals(sourcePort)) {
                if (ref.receiverAddr().equals(receiverAddr) && ref.inputPortId().equals(inputPortId)) {
                    return true;
                }
                count++;
            }
        }
        return count < cfg.maxFanOutPerPort();
    }

    public int getFanOutCount(NodeAddr sourceAddr, String sourcePort) {
        Set<SubscriberRef> subs = reverseIndex.get(sourceAddr);
        if (subs == null) {
            return 0;
        }
        int count = 0;
        for (SubscriberRef ref : subs) {
            if (ref.sourcePortId().equals(sourcePort)) {
                count++;
            }
        }
        return count;
    }

    public int getReverseIndexSourceCount() {
        return reverseIndex.size();
    }

    public Set<SubscriberRef> getSubscribers(NodeAddr sourceAddr) {
        Set<SubscriberRef> subs = reverseIndex.get(sourceAddr);
        return subs == null ? Collections.emptySet() : Collections.unmodifiableSet(subs);
    }

    public boolean hasSubscribers(NodeAddr sourceAddr) {
        Set<SubscriberRef> subs = reverseIndex.get(sourceAddr);
        return subs != null && !subs.isEmpty();
    }

    public void scheduleDirty(GridPos pos) {
        scheduleDirty(NodeAddr.of(pos));
    }

    /**
     * Schedules a node for evaluation during the current tick (or defers to next tick if already evaluated this tick).
     */
    public void scheduleDirty(NodeAddr addr) {
        if (activeTickQueue != null) {
            if (evaluatedThisTick.contains(addr)) {
                nextTickQueue.add(addr);
                deferredCycleNodes.add(addr);
                return;
            }
            if (activeQueuedSet.add(addr)) {
                activeTickQueue.add(new QueuedNode(addr, rankOf(addr)));
            }
            return;
        }
        pendingDirty.add(addr);
    }

    public void scheduleNextTick(GridPos pos) {
        scheduleNextTick(NodeAddr.of(pos));
    }

    public void scheduleNextTick(NodeAddr addr) {
        nextTickQueue.add(addr);
    }

    public void notifyOutputsChanged(GridPos sourcePos) {
        notifyOutputsChanged(NodeAddr.of(sourcePos));
    }

    public void notifyOutputsChanged(NodeAddr sourceAddr) {
        Set<SubscriberRef> subs = reverseIndex.get(sourceAddr);
        if (subs == null || subs.isEmpty()) {
            return;
        }
        for (SubscriberRef ref : new ArrayList<>(subs)) {
            if (host.isPositionLoaded(ref.receiverAddr().pos())) {
                scheduleDirty(ref.receiverAddr());
            }
        }
    }

    public boolean isScopeThrottled(long scopeKey) {
        ScopeThrottleState state = scopeThrottles.get(scopeKey);
        return state != null && state.throttledUntilTick >= host.getCurrentTick();
    }

    public boolean wasDeferredForCycle(GridPos pos) {
        return wasDeferredForCycle(NodeAddr.of(pos));
    }

    public boolean wasDeferredForCycle(NodeAddr addr) {
        return deferredCycleNodes.contains(addr);
    }

    /**
     * Temporarily spoofs/overrides an output port's value for bench-testing without unplugging
     * physical sensors. Immediately schedules downstream subscribers dirty; cleared on world reload.
     */
    public void setPortOverride(NodeAddr sourceAddr, String outputPortId, WireValue value) {
        if (sourceAddr == null || outputPortId == null || outputPortId.isEmpty()) {
            return;
        }
        if (value == null) {
            clearPortOverride(sourceAddr, outputPortId);
            return;
        }
        forcedOutputs.put(new PortOverrideKey(sourceAddr, outputPortId), value);
        notifyOutputsChanged(sourceAddr);
    }

    /** Removes a single port's Signal Override and restores live sensor propagation immediately. */
    public boolean clearPortOverride(NodeAddr sourceAddr, String outputPortId) {
        if (sourceAddr == null || outputPortId == null || forcedOutputs.isEmpty()) {
            return false;
        }
        boolean removed = forcedOutputs.remove(new PortOverrideKey(sourceAddr, outputPortId)) != null;
        if (removed) {
            notifyOutputsChanged(sourceAddr);
        }
        return removed;
    }

    /** Clears all transient Signal Overrides attached to {@code sourceAddr}. */
    public int clearAllOverridesForNode(NodeAddr sourceAddr) {
        if (sourceAddr == null || forcedOutputs.isEmpty()) {
            return 0;
        }
        int removed = 0;
        Iterator<PortOverrideKey> it = forcedOutputs.keySet().iterator();
        while (it.hasNext()) {
            if (sourceAddr.equals(it.next().addr())) {
                it.remove();
                removed++;
            }
        }
        if (removed > 0) {
            notifyOutputsChanged(sourceAddr);
        }
        return removed;
    }

    public WireValue getPortOverride(NodeAddr sourceAddr, String outputPortId) {
        if (forcedOutputs.isEmpty() || sourceAddr == null || outputPortId == null) {
            return null;
        }
        return forcedOutputs.get(new PortOverrideKey(sourceAddr, outputPortId));
    }

    public boolean hasAnyOverrideForNode(NodeAddr sourceAddr) {
        if (forcedOutputs.isEmpty() || sourceAddr == null) {
            return false;
        }
        for (PortOverrideKey key : forcedOutputs.keySet()) {
            if (sourceAddr.equals(key.addr())) {
                return true;
            }
        }
        return false;
    }

    public WireValue getEffectiveOutputValue(NodeAddr sourceAddr, WireNode sourceNode, String outputPortId) {
        if (!forcedOutputs.isEmpty() && sourceAddr != null && outputPortId != null) {
            WireValue forced = forcedOutputs.get(new PortOverrideKey(sourceAddr, outputPortId));
            if (forced != null) {
                return forced;
            }
        }
        return sourceNode != null ? sourceNode.getOutputValue(outputPortId) : null;
    }

    /**
     * Executes one server tick of deterministic topological dirty-queue propagation,
     * enforcing 1-tick cycle deferral and global/scoped budgets.
     */
    public int tick() {
        WireGraphConfig cfg = configSupplier.get();
        long tick = host.getCurrentTick();

        evaluatedThisTick.clear();
        deferredCycleNodes.clear();

        if (pendingDirty.isEmpty() && nextTickQueue.isEmpty()) {
            return 0;
        }

        if (topologyDirty) {
            rebuildTopologicalRanks();
        }

        PriorityQueue<QueuedNode> queue = new PriorityQueue<>(pendingDirty.size() + nextTickQueue.size() + 8);
        activeQueuedSet.clear();
        for (NodeAddr addr : pendingDirty) {
            if (activeQueuedSet.add(addr)) {
                queue.add(new QueuedNode(addr, rankOf(addr)));
            }
        }
        pendingDirty.clear();
        for (NodeAddr addr : nextTickQueue) {
            if (activeQueuedSet.add(addr)) {
                queue.add(new QueuedNode(addr, rankOf(addr)));
            }
        }
        nextTickQueue.clear();

        int globalEvals = 0;
        Map<Long, Integer> scopeEvals = new HashMap<>();
        Set<Long> scopesHitBudgetThisTick = new HashSet<>();

        activeTickQueue = queue;
        try {
            while (!queue.isEmpty()) {
                if (globalEvals >= cfg.globalEvalBudgetPerTick()) {
                    while (!queue.isEmpty()) {
                        NodeAddr remaining = queue.poll().addr();
                        activeQueuedSet.remove(remaining);
                        nextTickQueue.add(remaining);
                    }
                    break;
                }

                NodeAddr addr = queue.poll().addr();
                activeQueuedSet.remove(addr);

                if (!host.isPositionLoaded(addr.pos())) {
                    continue;
                }

                long scopeKey = host.getScopeKey(addr.pos());
                ScopeThrottleState throttleState = scopeThrottles.get(scopeKey);
                if (throttleState != null && throttleState.throttledUntilTick >= tick) {
                    if (tick % cfg.throttledStepIntervalTicks() != 0) {
                        nextTickQueue.add(addr);
                        continue;
                    }
                }

                int usedInScope = scopeEvals.getOrDefault(scopeKey, 0);
                if (usedInScope >= cfg.scopeEvalBudgetPerTick()) {
                    scopesHitBudgetThisTick.add(scopeKey);
                    nextTickQueue.add(addr);
                    continue;
                }

                if (evaluatedThisTick.contains(addr)) {
                    deferredCycleNodes.add(addr);
                    nextTickQueue.add(addr);
                    continue;
                }

                WireNode node = host.getNode(addr);
                if (node == null) {
                    continue;
                }

                evaluatedThisTick.add(addr);
                globalEvals++;
                scopeEvals.put(scopeKey, usedInScope + 1);

                boolean outputsChanged = evaluateNode(addr, node, tick);
                if (outputsChanged) {
                    host.markNodeChanged(addr);
                    notifyOutputsChanged(addr);
                }
            }
        } finally {
            activeTickQueue = null;
            activeQueuedSet.clear();
        }

        updateScopeThrottleStates(tick, cfg, scopeEvals.keySet(), scopesHitBudgetThisTick);
        return globalEvals;
    }

    /**
     * Computes deterministic topological ranks across the wired graph using iterative Tarjan SCC
     * condensation so acyclic paths always evaluate upstream-before-downstream regardless of
     * block placement or chunk load order, without risking recursion stack overflows on long chains.
     */
    private void rebuildTopologicalRanks() {
        topologyDirty = false;
        topoRanks.clear();

        if (reverseIndex.isEmpty() && registeredSourcesByReceiver.isEmpty()) {
            return;
        }

        Set<NodeAddr> vertexSet = new HashSet<>(reverseIndex.size() + registeredSourcesByReceiver.size());
        vertexSet.addAll(reverseIndex.keySet());
        vertexSet.addAll(registeredSourcesByReceiver.keySet());
        int n = vertexSet.size();
        if (n == 0) {
            return;
        }

        List<NodeAddr> vertices = new ArrayList<>(vertexSet);
        vertices.sort(WireGraphEngine::compareNodeAddr);

        Map<NodeAddr, Integer> indexOf = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) {
            indexOf.put(vertices.get(i), i);
        }

        // Deduplicated, sorted outgoing adjacency list (self-loops omitted so they defer on re-trigger)
        int[][] adj = new int[n][];
        for (int u = 0; u < n; u++) {
            Set<SubscriberRef> subs = reverseIndex.get(vertices.get(u));
            if (subs == null || subs.isEmpty()) {
                adj[u] = new int[0];
                continue;
            }
            Set<Integer> targets = new HashSet<>();
            for (SubscriberRef ref : subs) {
                Integer v = indexOf.get(ref.receiverAddr());
                if (v != null && v != u) {
                    targets.add(v);
                }
            }
            int[] arr = new int[targets.size()];
            int idx = 0;
            for (int v : targets) {
                arr[idx++] = v;
            }
            Arrays.sort(arr);
            adj[u] = arr;
        }

        int[] disc = new int[n];
        Arrays.fill(disc, -1);
        int[] low = new int[n];
        boolean[] onStack = new boolean[n];
        int[] tarjanStack = new int[n];
        int tarjanTop = 0;

        int[] dfsNode = new int[n];
        int[] dfsEdgeIdx = new int[n];
        int dfsTop = 0;

        int timer = 0;
        List<int[]> sccsReverseTopo = new ArrayList<>();

        for (int start = 0; start < n; start++) {
            if (disc[start] != -1) {
                continue;
            }
            disc[start] = low[start] = timer++;
            tarjanStack[tarjanTop++] = start;
            onStack[start] = true;
            dfsNode[dfsTop] = start;
            dfsEdgeIdx[dfsTop] = 0;
            dfsTop++;

            while (dfsTop > 0) {
                int u = dfsNode[dfsTop - 1];
                int ei = dfsEdgeIdx[dfsTop - 1];
                int[] neighbors = adj[u];
                if (ei < neighbors.length) {
                    dfsEdgeIdx[dfsTop - 1] = ei + 1;
                    int v = neighbors[ei];
                    if (disc[v] == -1) {
                        disc[v] = low[v] = timer++;
                        tarjanStack[tarjanTop++] = v;
                        onStack[v] = true;
                        dfsNode[dfsTop] = v;
                        dfsEdgeIdx[dfsTop] = 0;
                        dfsTop++;
                    } else if (onStack[v] && disc[v] < low[u]) {
                        low[u] = disc[v];
                    }
                } else {
                    dfsTop--;
                    if (low[u] == disc[u]) {
                        int startIdx = tarjanTop;
                        int w;
                        do {
                            w = tarjanStack[--tarjanTop];
                            onStack[w] = false;
                        } while (w != u);
                        int len = startIdx - tarjanTop;
                        int[] scc = new int[len];
                        System.arraycopy(tarjanStack, tarjanTop, scc, 0, len);
                        if (len > 1) {
                            Arrays.sort(scc);
                        }
                        sccsReverseTopo.add(scc);
                    }
                    if (dfsTop > 0) {
                        int parent = dfsNode[dfsTop - 1];
                        if (low[u] < low[parent]) {
                            low[parent] = low[u];
                        }
                    }
                }
            }
        }

        int rank = 0;
        for (int i = sccsReverseTopo.size() - 1; i >= 0; i--) {
            for (int v : sccsReverseTopo.get(i)) {
                topoRanks.put(vertices.get(v), rank++);
            }
        }
    }

    private void updateScopeThrottleStates(
            long tick,
            WireGraphConfig cfg,
            Set<Long> activeScopes,
            Set<Long> hitScopes
    ) {
        for (Long scopeKey : hitScopes) {
            ScopeThrottleState state = scopeThrottles.computeIfAbsent(scopeKey, ignored -> new ScopeThrottleState());
            state.consecutiveBudgetHits++;
            if (state.consecutiveBudgetHits >= cfg.throttleStrikeThreshold()) {
                state.throttledUntilTick = tick + cfg.throttleCooldownTicks();
            }
        }
        for (Long scopeKey : activeScopes) {
            if (!hitScopes.contains(scopeKey)) {
                ScopeThrottleState state = scopeThrottles.get(scopeKey);
                if (state != null) {
                    state.consecutiveBudgetHits = 0;
                    if (state.throttledUntilTick < tick) {
                        scopeThrottles.remove(scopeKey);
                    }
                }
            }
        }
    }

    private boolean evaluateNode(NodeAddr addr, WireNode node, long tick) {
        WireGraphConfig cfg = configSupplier.get();
        Map<String, WireConnection> connections = node.getInputConnections();
        Map<String, WireValue> resolvedInputs = new HashMap<>();
        Set<String> unloadedPorts = new HashSet<>();
        Set<String> overstretchedPorts = new HashSet<>();
        List<String> stalePortsToPrune = null;

        GraceWindow grace = pendingGraceWindows.get(addr);
        boolean inGraceWindow = grace != null && tick < grace.untilTick();
        if (grace != null && !inGraceWindow) {
            pendingGraceWindows.remove(addr);
            if (pendingGraceWindows.isEmpty()) {
                explicitlyRemovedAtTick.clear();
            }
        }
        boolean waitingForPartner = false;

        for (PortSpec spec : node.getPorts()) {
            if (spec.direction() != PortDirection.INPUT) {
                continue;
            }
            String inputId = spec.id();
            WireConnection conn = connections.get(inputId);
            if (conn != null) {
                if (conn.linkMode() == com.exotria.createbrasswire.core.port.WireLinkMode.LOCAL_RELATIVE
                        && conn.isOverstretched(addr.pos(), cfg.maxLocalWireLength())) {
                    // Keep over-stretched wire attached (rendered red) rather than auto-snapping;
                    // treat its input as inactive until the blocks return within range.
                    overstretchedPorts.add(inputId);
                    resolvedInputs.put(inputId, resolveUnconnectedInput(node, spec));
                    continue;
                }
                NodeAddr sourceAddr = conn.resolveSourceAddr(addr.pos());
                if (!host.isPositionLoaded(sourceAddr.pos())) {
                    unloadedPorts.add(inputId);
                    WireValue cached = node.getCachedInputValue(inputId);
                    resolvedInputs.put(inputId, cached != null ? cached : spec.defaultValue());
                } else {
                    WireNode sourceNode = host.getNode(sourceAddr);
                    if (sourceNode == null || !sourceNode.hasOutputPort(conn.sourcePort())) {
                        Long removedTick = grace != null ? explicitlyRemovedAtTick.get(sourceAddr) : null;
                        boolean removedDuringGrace = removedTick != null && removedTick >= grace.startTick();
                        if (inGraceWindow && sourceNode == null && !removedDuringGrace) {
                            // Layer-by-layer Schematicannon printing: hold wire until partner block arrives.
                            waitingForPartner = true;
                            resolvedInputs.put(inputId, resolveUnconnectedInput(node, spec));
                        } else {
                            if (stalePortsToPrune == null) {
                                stalePortsToPrune = new ArrayList<>();
                            }
                            stalePortsToPrune.add(inputId);
                            resolvedInputs.put(inputId, resolveUnconnectedInput(node, spec));
                        }
                    } else {
                        WireValue liveVal = getEffectiveOutputValue(sourceAddr, sourceNode, conn.sourcePort());
                        if (liveVal == null) {
                            liveVal = spec.defaultValue();
                        }
                        node.setCachedInputValue(inputId, liveVal);
                        resolvedInputs.put(inputId, liveVal);
                    }
                }
            } else {
                resolvedInputs.put(inputId, resolveUnconnectedInput(node, spec));
            }
        }

        if (inGraceWindow && !waitingForPartner) {
            pendingGraceWindows.remove(addr);
            if (pendingGraceWindows.isEmpty()) {
                explicitlyRemovedAtTick.clear();
            }
        }

        if (stalePortsToPrune != null) {
            for (String stalePort : stalePortsToPrune) {
                host.pruneConnection(addr, stalePort);
            }
            registerNode(addr, node);
        }

        WireEvaluationContext evalCtx = new WireEvaluationContext() {
            @Override
            public long currentTick() {
                return tick;
            }

            @Override
            public WireValue getInput(String inputPortId) {
                WireValue v = resolvedInputs.get(inputPortId);
                if (v != null) {
                    return v;
                }
                PortSpec spec = node.findPort(inputPortId, PortDirection.INPUT);
                return spec != null ? spec.defaultValue() : WireValue.ZERO;
            }

            @Override
            public boolean isConnected(String inputPortId) {
                return connections.containsKey(inputPortId) && !overstretchedPorts.contains(inputPortId);
            }

            @Override
            public boolean isSourceUnloaded(String inputPortId) {
                return unloadedPorts.contains(inputPortId);
            }

            @Override
            public boolean hasAnyUnloadedInput() {
                return !unloadedPorts.isEmpty();
            }

            @Override
            public void requestNextTick() {
                scheduleNextTick(addr);
            }
        };

        return node.evaluate(evalCtx);
    }

    private static WireValue resolveUnconnectedInput(WireNode node, PortSpec spec) {
        WireValue constant = node.getConstantOverride(spec.id());
        return constant != null ? constant : spec.defaultValue();
    }

    /**
     * Periodic bounded lazy sweep that removes dead/unloaded entries from the ephemeral reverse index.
     */
    public int sweepStaleEntries(int maxSourcesToInspect) {
        if (pendingGraceWindows.isEmpty() && !explicitlyRemovedAtTick.isEmpty()) {
            explicitlyRemovedAtTick.clear();
        }
        if (reverseIndex.isEmpty() || maxSourcesToInspect <= 0) {
            sweepSnapshot = null;
            sweepIndex = 0;
            return 0;
        }
        if (sweepSnapshot == null || sweepIndex >= sweepSnapshot.size()) {
            sweepSnapshot = new ArrayList<>(reverseIndex.keySet());
            sweepIndex = 0;
        }
        int inspected = 0;
        int removed = 0;
        while (sweepIndex < sweepSnapshot.size() && inspected < maxSourcesToInspect) {
            NodeAddr sourceAddr = sweepSnapshot.get(sweepIndex++);
            Set<SubscriberRef> subs = reverseIndex.get(sourceAddr);
            if (subs == null) {
                continue;
            }
            inspected++;
            Iterator<SubscriberRef> subIt = subs.iterator();
            while (subIt.hasNext()) {
                SubscriberRef ref = subIt.next();
                if (!host.isPositionLoaded(ref.receiverAddr().pos())) {
                    subIt.remove();
                    removeRegisteredSourceForReceiver(ref.receiverAddr(), sourceAddr);
                    removed++;
                } else {
                    WireNode recv = host.getNode(ref.receiverAddr());
                    if (recv == null || !recv.getInputConnections().containsKey(ref.inputPortId())) {
                        subIt.remove();
                        removeRegisteredSourceForReceiver(ref.receiverAddr(), sourceAddr);
                        removed++;
                    }
                }
            }
            if (subs.isEmpty()) {
                reverseIndex.remove(sourceAddr);
                if (!suppressSubscriptionCallbacks) {
                    host.onSourceSubscriptionChanged(sourceAddr, false);
                }
            }
        }
        if (sweepIndex >= sweepSnapshot.size()) {
            sweepSnapshot = null;
            sweepIndex = 0;
        }
        if (removed > 0) {
            topologyDirty = true;
        }
        return removed;
    }

    private void removeRegisteredSourceForReceiver(NodeAddr receiverAddr, NodeAddr sourceAddr) {
        List<NodeAddr> sources = registeredSourcesByReceiver.get(receiverAddr);
        if (sources != null) {
            sources.remove(sourceAddr);
            if (sources.isEmpty()) {
                registeredSourcesByReceiver.remove(receiverAddr);
            }
        }
    }

    public int getRegisteredReceiverCount() {
        return registeredSourcesByReceiver.size();
    }

    public int getTotalEdgeCount() {
        int edges = 0;
        for (Set<SubscriberRef> set : reverseIndex.values()) {
            edges += set.size();
        }
        return edges;
    }

    public int getActiveThrottledScopeCount() {
        long now = host.getCurrentTick();
        int count = 0;
        for (ScopeThrottleState st : scopeThrottles.values()) {
            if (now < st.throttledUntilTick) {
                count++;
            }
        }
        return count;
    }

    public int getLastTickEvaluations() {
        return evaluatedThisTick.size();
    }
}
