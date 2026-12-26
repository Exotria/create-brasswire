package com.exotria.createbrasswire.core.graph;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Event-driven dirty-queue wire propagation engine with:
 * <ul>
 *     <li>Deduplicated FIFO evaluation queue</li>
 *     <li>Deterministic 1-tick cycle deferral on same-tick re-entry</li>
 *     <li>Global and per-scope (chunk / contraption) evaluation budgets with isolated throttling</li>
 *     <li>Ephemeral reverse subscriber index with periodic lazy sweeping (zero memory leaks)</li>
 *     <li>Chunk-unload resilience (holds last known value, never force-loads, prunes only confirmed loaded missing endpoints)</li>
 * </ul>
 */
public final class WireGraphEngine {

    public record SubscriberRef(GridPos receiverPos, String inputPortId, String sourcePortId) {}

    private static final class ScopeThrottleState {
        int consecutiveBudgetHits;
        long throttledUntilTick = Long.MIN_VALUE;
    }

    private final WireGraphHost host;
    private final Supplier<WireGraphConfig> configSupplier;

    private final Map<GridPos, Set<SubscriberRef>> reverseIndex = new HashMap<>();
    private final Map<GridPos, List<GridPos>> registeredSourcesByReceiver = new HashMap<>();

    private final ArrayDeque<GridPos> activeQueue = new ArrayDeque<>();
    private final Set<GridPos> activeQueuedSet = new HashSet<>();

    private final LinkedHashSet<GridPos> nextTickQueue = new LinkedHashSet<>();
    private final Set<GridPos> evaluatedThisTick = new HashSet<>();
    private final Set<GridPos> deferredCycleNodes = new HashSet<>();

    private final Map<Long, ScopeThrottleState> scopeThrottles = new HashMap<>();

    private Iterator<Map.Entry<GridPos, Set<SubscriberRef>>> sweepCursor = null;

    public WireGraphEngine(WireGraphHost host, Supplier<WireGraphConfig> configSupplier) {
        this.host = host;
        this.configSupplier = configSupplier;
    }

    public WireGraphEngine(WireGraphHost host, WireGraphConfig config) {
        this(host, () -> config);
    }

    /**
     * Registers or refreshes a receiving node's outgoing subscriptions in the ephemeral reverse index.
     */
    public void registerNode(GridPos receiverPos, WireNode node) {
        unregisterReceiverSubscriptions(receiverPos);
        if (node == null) {
            return;
        }
        Map<String, WireConnection> connections = node.getInputConnections();
        if (connections.isEmpty()) {
            return;
        }
        List<GridPos> sources = new ArrayList<>(connections.size());
        for (Map.Entry<String, WireConnection> entry : connections.entrySet()) {
            String inputPortId = entry.getKey();
            WireConnection conn = entry.getValue();
            GridPos sourcePos = conn.resolveSourcePos(receiverPos);
            sources.add(sourcePos);
            reverseIndex
                    .computeIfAbsent(sourcePos, ignored -> new LinkedHashSet<>())
                    .add(new SubscriberRef(receiverPos, inputPortId, conn.sourcePort()));
        }
        registeredSourcesByReceiver.put(receiverPos, sources);
    }

    /**
     * Removes a node from the reverse subscriber index (called on unload or removal).
     */
    public void unregisterNode(GridPos pos) {
        unregisterReceiverSubscriptions(pos);
        // Notify any loaded receivers subscribed to this node if it was removed (chunk still loaded)
        Set<SubscriberRef> subs = reverseIndex.get(pos);
        if (subs != null) {
            for (SubscriberRef ref : new ArrayList<>(subs)) {
                if (host.isPositionLoaded(ref.receiverPos())) {
                    scheduleDirty(ref.receiverPos());
                }
            }
        }
    }

    private void unregisterReceiverSubscriptions(GridPos receiverPos) {
        List<GridPos> prevSources = registeredSourcesByReceiver.remove(receiverPos);
        if (prevSources == null) {
            return;
        }
        for (GridPos src : prevSources) {
            Set<SubscriberRef> subs = reverseIndex.get(src);
            if (subs != null) {
                subs.removeIf(ref -> ref.receiverPos().equals(receiverPos));
                if (subs.isEmpty()) {
                    reverseIndex.remove(src);
                }
            }
        }
    }

    /**
     * Checks whether adding another subscriber to {@code (sourcePos, sourcePort)} respects the configured fan-out cap.
     */
    public boolean canAddSubscriber(GridPos sourcePos, String sourcePort, GridPos receiverPos, String inputPortId) {
        WireGraphConfig cfg = configSupplier.get();
        Set<SubscriberRef> subs = reverseIndex.get(sourcePos);
        if (subs == null) {
            return true;
        }
        int count = 0;
        for (SubscriberRef ref : subs) {
            if (ref.sourcePortId().equals(sourcePort)) {
                if (ref.receiverPos().equals(receiverPos) && ref.inputPortId().equals(inputPortId)) {
                    return true; // replacing existing connection on same input port
                }
                count++;
            }
        }
        return count < cfg.maxFanOutPerPort();
    }

    public int getFanOutCount(GridPos sourcePos, String sourcePort) {
        Set<SubscriberRef> subs = reverseIndex.get(sourcePos);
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

    public Set<SubscriberRef> getSubscribers(GridPos sourcePos) {
        Set<SubscriberRef> subs = reverseIndex.get(sourcePos);
        return subs == null ? Collections.emptySet() : Collections.unmodifiableSet(subs);
    }

    /**
     * Schedules a node for evaluation during the current tick (or defers to next tick if already evaluated this tick).
     */
    public void scheduleDirty(GridPos pos) {
        if (evaluatedThisTick.contains(pos)) {
            nextTickQueue.add(pos);
            deferredCycleNodes.add(pos);
            return;
        }
        if (activeQueuedSet.add(pos)) {
            activeQueue.addLast(pos);
        }
    }

    /**
     * Explicitly schedules a node to evaluate on the next server tick (timers, smoothers, delays, PIDs).
     */
    public void scheduleNextTick(GridPos pos) {
        nextTickQueue.add(pos);
    }

    /**
     * Notifies all loaded subscribers of {@code sourcePos} that one or more of its outputs changed.
     */
    public void notifyOutputsChanged(GridPos sourcePos) {
        Set<SubscriberRef> subs = reverseIndex.get(sourcePos);
        if (subs == null || subs.isEmpty()) {
            return;
        }
        for (SubscriberRef ref : new ArrayList<>(subs)) {
            if (host.isPositionLoaded(ref.receiverPos())) {
                scheduleDirty(ref.receiverPos());
            }
        }
    }

    public boolean isScopeThrottled(long scopeKey) {
        ScopeThrottleState state = scopeThrottles.get(scopeKey);
        return state != null && state.throttledUntilTick >= host.getCurrentTick();
    }

    public boolean wasDeferredForCycle(GridPos pos) {
        return deferredCycleNodes.contains(pos);
    }

    /**
     * Executes one server tick of dirty-queue propagation, enforcing cycle deferral and global/scoped budgets.
     *
     * @return number of node evaluations executed this tick
     */
    public int tick() {
        WireGraphConfig cfg = configSupplier.get();
        long tick = host.getCurrentTick();

        // Promote next-tick queue items into active queue
        if (!nextTickQueue.isEmpty()) {
            for (GridPos pos : nextTickQueue) {
                if (activeQueuedSet.add(pos)) {
                    activeQueue.addLast(pos);
                }
            }
            nextTickQueue.clear();
        }

        evaluatedThisTick.clear();
        deferredCycleNodes.clear();

        int globalEvals = 0;
        Map<Long, Integer> scopeEvals = new HashMap<>();
        Set<Long> scopesHitBudgetThisTick = new HashSet<>();

        while (!activeQueue.isEmpty()) {
            if (globalEvals >= cfg.globalEvalBudgetPerTick()) {
                // Defer remaining queued nodes to next tick
                while (!activeQueue.isEmpty()) {
                    GridPos remaining = activeQueue.pollFirst();
                    activeQueuedSet.remove(remaining);
                    nextTickQueue.add(remaining);
                }
                break;
            }

            GridPos pos = activeQueue.pollFirst();
            activeQueuedSet.remove(pos);

            if (!host.isPositionLoaded(pos)) {
                continue;
            }

            long scopeKey = host.getScopeKey(pos);
            ScopeThrottleState throttleState = scopeThrottles.get(scopeKey);
            if (throttleState != null && throttleState.throttledUntilTick >= tick) {
                if (tick % cfg.throttledStepIntervalTicks() != 0) {
                    nextTickQueue.add(pos);
                    continue;
                }
            }

            int usedInScope = scopeEvals.getOrDefault(scopeKey, 0);
            if (usedInScope >= cfg.scopeEvalBudgetPerTick()) {
                scopesHitBudgetThisTick.add(scopeKey);
                nextTickQueue.add(pos);
                continue;
            }

            if (evaluatedThisTick.contains(pos)) {
                deferredCycleNodes.add(pos);
                nextTickQueue.add(pos);
                continue;
            }

            WireNode node = host.getNode(pos);
            if (node == null) {
                continue;
            }

            evaluatedThisTick.add(pos);
            globalEvals++;
            scopeEvals.put(scopeKey, usedInScope + 1);

            boolean outputsChanged = evaluateNode(pos, node, tick);
            if (outputsChanged) {
                host.markNodeChanged(pos);
                notifyOutputsChanged(pos);
            }
        }

        updateScopeThrottleStates(tick, cfg, scopeEvals.keySet(), scopesHitBudgetThisTick);
        return globalEvals;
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

    private boolean evaluateNode(GridPos pos, WireNode node, long tick) {
        Map<String, WireConnection> connections = node.getInputConnections();
        Map<String, WireValue> resolvedInputs = new HashMap<>();
        Set<String> unloadedPorts = new HashSet<>();
        List<String> stalePortsToPrune = null;

        for (PortSpec spec : node.getPorts()) {
            if (spec.direction() != PortDirection.INPUT) {
                continue;
            }
            String inputId = spec.id();
            WireConnection conn = connections.get(inputId);
            if (conn != null) {
                GridPos sourcePos = conn.resolveSourcePos(pos);
                if (!host.isPositionLoaded(sourcePos)) {
                    // Chunk unloaded: hold last known value, NEVER prune or force-load
                    unloadedPorts.add(inputId);
                    WireValue cached = node.getCachedInputValue(inputId);
                    resolvedInputs.put(inputId, cached != null ? cached : spec.defaultValue());
                } else {
                    WireNode sourceNode = host.getNode(sourcePos);
                    if (sourceNode == null || !sourceNode.hasOutputPort(conn.sourcePort())) {
                        // Confirmed missing/replaced while chunk IS loaded -> prune stale edge
                        if (stalePortsToPrune == null) {
                            stalePortsToPrune = new ArrayList<>();
                        }
                        stalePortsToPrune.add(inputId);
                        WireValue fallback = resolveUnconnectedInput(node, spec);
                        resolvedInputs.put(inputId, fallback);
                    } else {
                        WireValue liveVal = sourceNode.getOutputValue(conn.sourcePort());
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

        if (stalePortsToPrune != null) {
            for (String stalePort : stalePortsToPrune) {
                host.pruneConnection(pos, stalePort);
            }
            registerNode(pos, node);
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
                return connections.containsKey(inputPortId);
            }

            @Override
            public boolean isSourceUnloaded(String inputPortId) {
                return unloadedPorts.contains(inputPortId);
            }

            @Override
            public void requestNextTick() {
                scheduleNextTick(pos);
            }
        };

        return node.evaluate(evalCtx);
    }

    private static WireValue resolveUnconnectedInput(WireNode node, PortSpec spec) {
        WireValue constant = node.getConstantOverride(spec.id());
        return constant != null ? constant : spec.defaultValue();
    }

    /**
     * Periodic bounded lazy sweep that removes dead/unloaded entries from the ephemeral reverse index
     * so deleted Sable sublevels or unloaded chunks cannot leak memory.
     *
     * @param maxSourcesToInspect maximum number of map buckets to inspect in this slice
     * @return number of stale subscriber references removed
     */
    public int sweepStaleEntries(int maxSourcesToInspect) {
        if (reverseIndex.isEmpty() || maxSourcesToInspect <= 0) {
            sweepCursor = null;
            return 0;
        }
        if (sweepCursor == null || !sweepCursor.hasNext()) {
            sweepCursor = reverseIndex.entrySet().iterator();
        }
        int inspected = 0;
        int removed = 0;
        while (sweepCursor.hasNext() && inspected < maxSourcesToInspect) {
            Map.Entry<GridPos, Set<SubscriberRef>> entry = sweepCursor.next();
            inspected++;
            Set<SubscriberRef> subs = entry.getValue();
            Iterator<SubscriberRef> subIt = subs.iterator();
            while (subIt.hasNext()) {
                SubscriberRef ref = subIt.next();
                if (!host.isPositionLoaded(ref.receiverPos())) {
                    subIt.remove();
                    registeredSourcesByReceiver.remove(ref.receiverPos());
                    removed++;
                } else {
                    WireNode recv = host.getNode(ref.receiverPos());
                    if (recv == null || !recv.getInputConnections().containsKey(ref.inputPortId())) {
                        subIt.remove();
                        removed++;
                    }
                }
            }
            if (subs.isEmpty()) {
                sweepCursor.remove();
            }
        }
        if (!sweepCursor.hasNext()) {
            sweepCursor = null;
        }
        return removed;
    }
}
