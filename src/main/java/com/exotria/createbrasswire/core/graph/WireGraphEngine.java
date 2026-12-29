package com.exotria.createbrasswire.core.graph;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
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
 * Event-driven dirty-queue wire propagation engine supporting both single-node blocks and
 * multi-slot surface blocks via {@link NodeAddr}.
 */
public final class WireGraphEngine {

    public record SubscriberRef(NodeAddr receiverAddr, String inputPortId, String sourcePortId) {}

    private static final class ScopeThrottleState {
        int consecutiveBudgetHits;
        long throttledUntilTick = Long.MIN_VALUE;
    }

    private final WireGraphHost host;
    private final Supplier<WireGraphConfig> configSupplier;

    private final Map<NodeAddr, Set<SubscriberRef>> reverseIndex = new HashMap<>();
    private final Map<NodeAddr, List<NodeAddr>> registeredSourcesByReceiver = new HashMap<>();

    private final ArrayDeque<NodeAddr> activeQueue = new ArrayDeque<>();
    private final Set<NodeAddr> activeQueuedSet = new HashSet<>();

    private final LinkedHashSet<NodeAddr> nextTickQueue = new LinkedHashSet<>();
    private final Set<NodeAddr> evaluatedThisTick = new HashSet<>();
    private final Set<NodeAddr> deferredCycleNodes = new HashSet<>();

    private final Map<Long, ScopeThrottleState> scopeThrottles = new HashMap<>();

    private Iterator<Map.Entry<NodeAddr, Set<SubscriberRef>>> sweepCursor = null;

    public WireGraphEngine(WireGraphHost host, Supplier<WireGraphConfig> configSupplier) {
        this.host = host;
        this.configSupplier = configSupplier;
    }

    public WireGraphEngine(WireGraphHost host, WireGraphConfig config) {
        this(host, () -> config);
    }

    public void registerNode(GridPos receiverPos, WireNode node) {
        registerNode(NodeAddr.of(receiverPos), node);
    }

    /**
     * Registers or refreshes a receiving node's outgoing subscriptions in the ephemeral reverse index.
     */
    public void registerNode(NodeAddr receiverAddr, WireNode node) {
        unregisterReceiverSubscriptions(receiverAddr);
        if (node == null) {
            return;
        }
        Map<String, WireConnection> connections = node.getInputConnections();
        if (connections.isEmpty()) {
            return;
        }
        List<NodeAddr> sources = new ArrayList<>(connections.size());
        for (Map.Entry<String, WireConnection> entry : connections.entrySet()) {
            String inputPortId = entry.getKey();
            WireConnection conn = entry.getValue();
            NodeAddr sourceAddr = conn.resolveSourceAddr(receiverAddr.pos());
            sources.add(sourceAddr);
            reverseIndex
                    .computeIfAbsent(sourceAddr, ignored -> new LinkedHashSet<>())
                    .add(new SubscriberRef(receiverAddr, inputPortId, conn.sourcePort()));
        }
        registeredSourcesByReceiver.put(receiverAddr, sources);
    }

    public void unregisterNode(GridPos pos) {
        unregisterNode(NodeAddr.of(pos));
    }

    /**
     * Removes a node from the reverse subscriber index (called on unload or removal).
     */
    public void unregisterNode(NodeAddr addr) {
        unregisterReceiverSubscriptions(addr);
        Set<SubscriberRef> subs = reverseIndex.get(addr);
        if (subs != null) {
            for (SubscriberRef ref : new ArrayList<>(subs)) {
                if (host.isPositionLoaded(ref.receiverAddr().pos())) {
                    scheduleDirty(ref.receiverAddr());
                }
            }
        }
    }

    private void unregisterReceiverSubscriptions(NodeAddr receiverAddr) {
        List<NodeAddr> prevSources = registeredSourcesByReceiver.remove(receiverAddr);
        if (prevSources == null) {
            return;
        }
        for (NodeAddr src : prevSources) {
            Set<SubscriberRef> subs = reverseIndex.get(src);
            if (subs != null) {
                subs.removeIf(ref -> ref.receiverAddr().equals(receiverAddr));
                if (subs.isEmpty()) {
                    reverseIndex.remove(src);
                }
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

    public void scheduleDirty(GridPos pos) {
        scheduleDirty(NodeAddr.of(pos));
    }

    /**
     * Schedules a node for evaluation during the current tick (or defers to next tick if already evaluated this tick).
     */
    public void scheduleDirty(NodeAddr addr) {
        if (evaluatedThisTick.contains(addr)) {
            nextTickQueue.add(addr);
            deferredCycleNodes.add(addr);
            return;
        }
        if (activeQueuedSet.add(addr)) {
            activeQueue.addLast(addr);
        }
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
     * Executes one server tick of dirty-queue propagation, enforcing cycle deferral and global/scoped budgets.
     */
    public int tick() {
        WireGraphConfig cfg = configSupplier.get();
        long tick = host.getCurrentTick();

        if (!nextTickQueue.isEmpty()) {
            for (NodeAddr addr : nextTickQueue) {
                if (activeQueuedSet.add(addr)) {
                    activeQueue.addLast(addr);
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
                while (!activeQueue.isEmpty()) {
                    NodeAddr remaining = activeQueue.pollFirst();
                    activeQueuedSet.remove(remaining);
                    nextTickQueue.add(remaining);
                }
                break;
            }

            NodeAddr addr = activeQueue.pollFirst();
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

    private boolean evaluateNode(NodeAddr addr, WireNode node, long tick) {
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
                NodeAddr sourceAddr = conn.resolveSourceAddr(addr.pos());
                if (!host.isPositionLoaded(sourceAddr.pos())) {
                    unloadedPorts.add(inputId);
                    WireValue cached = node.getCachedInputValue(inputId);
                    resolvedInputs.put(inputId, cached != null ? cached : spec.defaultValue());
                } else {
                    WireNode sourceNode = host.getNode(sourceAddr);
                    if (sourceNode == null || !sourceNode.hasOutputPort(conn.sourcePort())) {
                        if (stalePortsToPrune == null) {
                            stalePortsToPrune = new ArrayList<>();
                        }
                        stalePortsToPrune.add(inputId);
                        resolvedInputs.put(inputId, resolveUnconnectedInput(node, spec));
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
                return connections.containsKey(inputPortId);
            }

            @Override
            public boolean isSourceUnloaded(String inputPortId) {
                return unloadedPorts.contains(inputPortId);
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
            Map.Entry<NodeAddr, Set<SubscriberRef>> entry = sweepCursor.next();
            inspected++;
            Set<SubscriberRef> subs = entry.getValue();
            Iterator<SubscriberRef> subIt = subs.iterator();
            while (subIt.hasNext()) {
                SubscriberRef ref = subIt.next();
                if (!host.isPositionLoaded(ref.receiverAddr().pos())) {
                    subIt.remove();
                    registeredSourcesByReceiver.remove(ref.receiverAddr());
                    removed++;
                } else {
                    WireNode recv = host.getNode(ref.receiverAddr());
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
