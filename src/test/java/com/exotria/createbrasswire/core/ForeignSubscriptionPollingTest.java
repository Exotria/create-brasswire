package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.graph.ForeignPollTracker;
import com.exotria.createbrasswire.core.graph.WireGraphConfig;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.graph.WireGraphHost;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForeignSubscriptionPollingTest {

    @Test
    void reverseIndexEmitsExactZeroToOneAndOneToZeroTransitionsWithoutChurn() {
        List<String> events = new ArrayList<>();
        Map<NodeAddr, WireNode> nodes = new HashMap<>();
        Set<GridPos> loaded = new HashSet<>();
        long[] tick = {0L};

        WireGraphHost host = new WireGraphHost() {
            @Override public long getCurrentTick() { return tick[0]; }
            @Override public boolean isPositionLoaded(GridPos pos) { return loaded.contains(pos); }
            @Override public WireNode getNode(NodeAddr addr) { return nodes.get(addr); }
            @Override public void markNodeChanged(NodeAddr addr) {}
            @Override public void pruneConnection(NodeAddr receiverAddr, String inputPortId) {}
            @Override public void updateConnection(NodeAddr receiverAddr, String inputPortId, WireConnection updated) {
                SinkNode sink = (SinkNode) nodes.get(receiverAddr);
                if (sink != null) {
                    sink.conns.put(inputPortId, updated);
                }
            }
            @Override public void onSourceSubscriptionChanged(NodeAddr sourceAddr, boolean hasSubscribers) {
                events.add((hasSubscribers ? "+" : "-") + sourceAddr.pos().x() + "," + sourceAddr.pos().z() + "#" + sourceAddr.slot());
            }
        };

        WireGraphEngine engine = new WireGraphEngine(host, () -> WireGraphConfig.DEFAULT);
        NodeAddr srcA = NodeAddr.of(1, 64, 0, 0);
        NodeAddr srcAMoved = NodeAddr.of(2, 64, 0, 0);
        NodeAddr recv1 = NodeAddr.of(10, 64, 0, 0);
        NodeAddr recv2 = NodeAddr.of(11, 64, 0, 0);

        loaded.add(srcA.pos());
        loaded.add(srcAMoved.pos());
        loaded.add(recv1.pos());
        loaded.add(recv2.pos());

        SinkNode s1 = new SinkNode();
        s1.conns.put("A", WireConnection.local(recv1, srcA, "Out", 0xFFFFFF));
        SinkNode s2 = new SinkNode();
        s2.conns.put("A", WireConnection.local(recv2, srcA, "Out", 0xFFFFFF));
        nodes.put(recv1, s1);
        nodes.put(recv2, s2);

        // 0 -> 1 fires "+"
        engine.registerNode(recv1, s1);
        assertEquals(List.of("+1,0#0"), events);
        assertTrue(engine.hasSubscribers(srcA));

        // Re-registering recv1 pointing to same source emits NO churn
        events.clear();
        engine.registerNode(recv1, s1);
        assertTrue(events.isEmpty());

        // 1 -> 2 emits NO extra "+"
        engine.registerNode(recv2, s2);
        assertTrue(events.isEmpty());

        // 2 -> 1 emits NO "-"
        engine.unregisterNode(recv1);
        assertTrue(events.isEmpty());

        // Moving source diffs oldSrc -> newSrc cleanly
        engine.notifyBlockMoved(srcA.pos(), srcAMoved.pos());
        assertEquals(List.of("-1,0#0", "+2,0#0"), events);
        events.clear();

        // Sweep when recv2 becomes unloaded removes edge and emits "-"
        loaded.remove(recv2.pos());
        engine.sweepStaleEntries(64);
        assertEquals(List.of("-2,0#0"), events);
        assertFalse(engine.hasSubscribers(srcAMoved));
    }

    @Test
    void foreignPollTrackerSleepsUnwiredPollsOnDeltaHandlesChunkReloadAndPrunesRemovedBlocks() {
        long[] tick = {0L};
        Set<GridPos> loaded = new HashSet<>();
        Map<NodeAddr, WireNode> allNodes = new HashMap<>();
        Set<GridPos> nativePositions = new HashSet<>();
        Map<GridPos, Integer> passiveIntervals = new HashMap<>();
        ForeignPollTracker tracker = new ForeignPollTracker();
        WireGraphEngine[] engineRef = new WireGraphEngine[1];

        ForeignPollTracker.ForeignNodeAccess access = new ForeignPollTracker.ForeignNodeAccess() {
            @Override public boolean isPositionLoaded(GridPos pos) { return loaded.contains(pos); }
            @Override public boolean isNativeEventDrivenNode(GridPos pos) { return nativePositions.contains(pos); }
            @Override public int getPassivePollIntervalTicks(GridPos pos) {
                return passiveIntervals.getOrDefault(pos, 0);
            }
            @Override public WireNode getForeignNode(NodeAddr addr) { return allNodes.get(addr); }
            @Override public void onForeignOutputsChanged(NodeAddr addr) {
                engineRef[0].notifyOutputsChanged(addr);
            }
        };

        WireGraphHost host = new WireGraphHost() {
            @Override public long getCurrentTick() { return tick[0]; }
            @Override public boolean isPositionLoaded(GridPos pos) { return loaded.contains(pos); }
            @Override public WireNode getNode(NodeAddr addr) { return allNodes.get(addr); }
            @Override public void markNodeChanged(NodeAddr addr) {}
            @Override public void pruneConnection(NodeAddr receiverAddr, String inputPortId) {
                SinkNode sink = (SinkNode) allNodes.get(receiverAddr);
                if (sink != null) {
                    sink.conns.remove(inputPortId);
                }
            }
            @Override public void onSourceSubscriptionChanged(NodeAddr sourceAddr, boolean hasSubscribers) {
                tracker.onSourceSubscriptionChanged(sourceAddr, hasSubscribers, access);
            }
        };

        WireGraphEngine engine = new WireGraphEngine(host, () -> WireGraphConfig.DEFAULT);
        engineRef[0] = engine;

        // 1. Unwired passive Lever sleeps at 0 polled positions and 0 polls
        GridPos leverPos = new GridPos(32, 64, 16); // chunk (2, 1)
        NodeAddr leverAddr = NodeAddr.of(leverPos, 0);
        LeverNode lever = new LeverNode();
        loaded.add(leverPos);
        allNodes.put(leverAddr, lever);
        passiveIntervals.put(leverPos, 2);
        assertEquals(0, tracker.getActivePolledPositionCount());
        assertEquals(0, tracker.tick(1L, access));

        // 2. Native Brasswire source never registers in ForeignPollTracker
        GridPos nativePos = new GridPos(0, 64, 0);
        NodeAddr nativeAddr = NodeAddr.of(nativePos, 0);
        loaded.add(nativePos);
        nativePositions.add(nativePos);
        allNodes.put(nativeAddr, new LeverNode());

        GridPos sinkPos = new GridPos(16, 64, 16); // chunk (1, 1) — within 32m of both nativePos and leverPos
        NodeAddr sinkAddr = NodeAddr.of(sinkPos, 0);
        loaded.add(sinkPos);
        SinkNode sink = new SinkNode();
        sink.conns.put("A", WireConnection.local(sinkAddr, nativeAddr, "Out", 0xFFFFFF));
        allNodes.put(sinkAddr, sink);
        engine.registerNode(sinkAddr, sink);
        assertEquals(0, tracker.getActivePolledPositionCount());

        // 3. Wiring Sink to Lever activates polling at interval 2
        sink.conns.put("A", WireConnection.local(sinkAddr, leverAddr, "Out", 0xFFFFFF));
        engine.registerNode(sinkAddr, sink);
        engine.scheduleDirty(sinkAddr);
        assertEquals(1, tracker.getActivePolledPositionCount());
        assertTrue(tracker.isPolling(leverPos));

        // Initial evaluation sees 0.0
        tick[0] = 1L;
        engine.tick();
        assertEquals(0.0, sink.lastInput.asNumber(), 1e-6);
        assertEquals(1, sink.evalCount);

        // Steady state across 10 ticks triggers ZERO downstream evaluations
        for (long t = 2; t <= 11; t++) {
            tick[0] = t;
            tracker.tick(t, access);
            engine.tick();
        }
        assertEquals(1, sink.evalCount);

        // Flip Lever -> propagates on the very next due poll tick (within 2 ticks)
        lever.power = 1.0;
        for (long t = 12; t <= 13; t++) {
            tick[0] = t;
            tracker.tick(t, access);
            engine.tick();
        }
        assertEquals(1.0, sink.lastInput.asNumber(), 1e-6);
        assertEquals(2, sink.evalCount);

        // 4. Chunk unload defers Lever polling; reload resumes and pushes fresh value
        loaded.remove(leverPos);
        for (long t = 14; t <= 16; t++) {
            tick[0] = t;
            tracker.tick(t, access);
        }
        assertEquals(0, tracker.getActivePolledPositionCount());
        assertEquals(1, tracker.getDeferredChunkCount());

        lever.power = 0.0;
        loaded.add(leverPos);
        tracker.onChunkLoaded(GridPos.packChunkKey(2, 1), access);
        assertEquals(1, tracker.getActivePolledPositionCount());
        assertEquals(0, tracker.getDeferredChunkCount());
        tick[0] = 17L;
        engine.tick();
        assertEquals(0.0, sink.lastInput.asNumber(), 1e-6);

        // 5. Breaking Lever wakes Sink -> engine prunes wire -> tracker drops back to 0
        allNodes.remove(leverAddr);
        passiveIntervals.remove(leverPos);
        for (long t = 18; t <= 20; t++) {
            tick[0] = t;
            tracker.tick(t, access);
            engine.tick();
        }
        assertTrue(sink.conns.isEmpty());
        assertEquals(0, tracker.getActivePolledPositionCount());
    }

    private static final class LeverNode implements WireNode {
        double power = 0.0;
        @Override public List<PortSpec> getPorts() { return List.of(PortSpec.numberOutput("Out")); }
        @Override public WireValue getOutputValue(String id) { return WireValue.ofNumber(power); }
        @Override public Map<String, WireConnection> getInputConnections() { return Collections.emptyMap(); }
        @Override public WireValue getCachedInputValue(String id) { return null; }
        @Override public void setCachedInputValue(String id, WireValue v) {}
        @Override public WireValue getConstantOverride(String id) { return null; }
        @Override public boolean evaluate(WireEvaluationContext ctx) { return false; }
    }

    private static final class SinkNode implements WireNode {
        final Map<String, WireConnection> conns = new LinkedHashMap<>();
        final Map<String, WireValue> cache = new HashMap<>();
        WireValue lastInput = WireValue.ZERO;
        int evalCount = 0;

        @Override public List<PortSpec> getPorts() { return List.of(PortSpec.numberInput("A", 0.0)); }
        @Override public WireValue getOutputValue(String id) { return WireValue.ZERO; }
        @Override public Map<String, WireConnection> getInputConnections() { return conns; }
        @Override public WireValue getCachedInputValue(String id) { return cache.get(id); }
        @Override public void setCachedInputValue(String id, WireValue v) { cache.put(id, v); }
        @Override public WireValue getConstantOverride(String id) { return null; }
        @Override public boolean evaluate(WireEvaluationContext ctx) {
            evalCount++;
            lastInput = ctx.getInput("A");
            return false;
        }
    }
}
