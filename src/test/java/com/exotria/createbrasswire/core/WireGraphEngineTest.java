package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.graph.WireGraphConfig;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.graph.WireGraphHost;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WireGraphEngineTest {

    private static final class TestNode implements WireNode {
        final WireGateOp op;
        final GateState state = new GateState();
        final Map<String, WireConnection> conns = new LinkedHashMap<>();
        final Map<String, WireValue> cached = new HashMap<>();
        final Map<String, WireValue> constants = new HashMap<>();
        final Map<String, WireValue> outputs = new HashMap<>();
        int evalCount = 0;

        TestNode(String gateId) {
            this.op = GateRegistry.get(gateId);
        }

        @Override
        public List<PortSpec> getPorts() {
            return op.ports();
        }

        @Override
        public WireValue getOutputValue(String portId) {
            return outputs.getOrDefault(portId, WireValue.ZERO);
        }

        @Override
        public Map<String, WireConnection> getInputConnections() {
            return conns;
        }

        @Override
        public WireValue getCachedInputValue(String inputPortId) {
            return cached.get(inputPortId);
        }

        @Override
        public void setCachedInputValue(String inputPortId, WireValue value) {
            cached.put(inputPortId, value);
        }

        @Override
        public WireValue getConstantOverride(String inputPortId) {
            return constants.get(inputPortId);
        }

        @Override
        public boolean evaluate(WireEvaluationContext context) {
            evalCount++;
            Map<String, WireValue> next = new LinkedHashMap<>();
            op.evaluate(new GateEvalContext(context, state, next, 200, 1024));
            boolean changed = false;
            for (PortSpec spec : op.ports()) {
                if (spec.direction() == PortDirection.OUTPUT) {
                    WireValue val = next.getOrDefault(spec.id(), spec.defaultValue());
                    if (!Objects.equals(outputs.put(spec.id(), val), val)) {
                        changed = true;
                    }
                }
            }
            return changed;
        }
    }

    private static final class MockHost implements WireGraphHost {
        long tick = 1;
        final Map<GridPos, TestNode> nodes = new HashMap<>();
        final Set<GridPos> unloaded = new HashSet<>();
        final Map<GridPos, List<String>> prunedLog = new HashMap<>();

        void put(GridPos pos, TestNode node, WireGraphEngine engine) {
            nodes.put(pos, node);
            engine.registerNode(pos, node);
        }

        @Override
        public long getCurrentTick() {
            return tick;
        }

        @Override
        public boolean isPositionLoaded(GridPos pos) {
            return !unloaded.contains(pos);
        }

        @Override
        public WireNode getNode(GridPos pos) {
            return unloaded.contains(pos) ? null : nodes.get(pos);
        }

        @Override
        public void markNodeChanged(GridPos pos) {}

        @Override
        public void pruneConnection(GridPos receiverPos, String inputPortId) {
            TestNode n = nodes.get(receiverPos);
            if (n != null) {
                n.conns.remove(inputPortId);
            }
            prunedLog.computeIfAbsent(receiverPos, ignored -> new java.util.ArrayList<>()).add(inputPortId);
        }
    }

    @Test
    void diamondFanInEvaluatesSinkOncePerTick() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos pSrc = new GridPos(0, 64, 0);
        GridPos pLeft = new GridPos(1, 64, 0);
        GridPos pRight = new GridPos(2, 64, 0);
        GridPos pSink = new GridPos(3, 64, 0);

        TestNode src = new TestNode("add");
        src.constants.put("A", WireValue.ofNumber(5));
        TestNode left = new TestNode("multiply");
        left.constants.put("B", WireValue.ofNumber(2));
        left.conns.put("A", WireConnection.local(pLeft, pSrc, "Out", 0xFFFFFF));

        TestNode right = new TestNode("add");
        right.constants.put("B", WireValue.ofNumber(3));
        right.conns.put("A", WireConnection.local(pRight, pSrc, "Out", 0xFFFFFF));

        TestNode sink = new TestNode("add");
        sink.conns.put("A", WireConnection.local(pSink, pLeft, "Out", 0xFFFFFF));
        sink.conns.put("B", WireConnection.local(pSink, pRight, "Out", 0xFFFFFF));

        host.put(pSrc, src, engine);
        host.put(pLeft, left, engine);
        host.put(pRight, right, engine);
        host.put(pSink, sink, engine);

        engine.scheduleDirty(pSrc);
        engine.tick();

        // left = 5*2 = 10, right = 5+3 = 8, sink = 10+8 = 18 evaluated ONCE
        assertEquals(18.0, sink.getOutputValue("Out").asNumber(), 1e-9);
        assertEquals(1, sink.evalCount);
    }

    @Test
    void selfLoopNotGateDefersOneTickWithoutStackOverflow() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos p = new GridPos(0, 64, 0);
        TestNode notGate = new TestNode("not");
        notGate.conns.put("A", WireConnection.local(p, p, "Out", 0xFFFFFF));
        host.put(p, notGate, engine);

        engine.scheduleDirty(p);
        engine.tick();
        assertTrue(notGate.getOutputValue("Out").asBoolean());
        assertTrue(engine.wasDeferredForCycle(p));

        host.tick++;
        engine.tick();
        assertFalse(notGate.getOutputValue("Out").asBoolean());

        host.tick++;
        engine.tick();
        assertTrue(notGate.getOutputValue("Out").asBoolean());
    }

    @Test
    void unloadedChunkHoldsCachedValueAndNeverPrunesWhileMissingLoadedPrunes() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos pSrc = new GridPos(0, 64, 0);
        GridPos pDst = new GridPos(32, 64, 0); // different chunk

        TestNode src = new TestNode("add");
        src.constants.put("A", WireValue.ofNumber(42));

        TestNode dst = new TestNode("add");
        dst.conns.put("A", WireConnection.local(pDst, pSrc, "Out", 0xFFFFFF));

        host.put(pSrc, src, engine);
        host.put(pDst, dst, engine);

        engine.scheduleDirty(pSrc);
        engine.tick();
        assertEquals(42.0, dst.getOutputValue("Out").asNumber(), 1e-9);

        // Unload source chunk -> receiver must keep cached 42 and NOT prune wire
        host.unloaded.add(pSrc);
        host.tick++;
        engine.scheduleDirty(pDst);
        engine.tick();
        assertEquals(42.0, dst.getOutputValue("Out").asNumber(), 1e-9);
        assertTrue(dst.conns.containsKey("A"));

        // Reload chunk, but source block was broken -> MUST prune stale wire
        host.unloaded.remove(pSrc);
        host.nodes.remove(pSrc);
        host.tick++;
        engine.scheduleDirty(pDst);
        engine.tick();
        assertFalse(dst.conns.containsKey("A"));
        assertEquals(0.0, dst.getOutputValue("Out").asNumber(), 1e-9);
    }

    @Test
    void perChunkBudgetThrottlesOffendingChunkOnly() {
        MockHost host = new MockHost();
        // Tiny per-chunk budget of 2 evals/tick, 2 strikes to throttle, 4-tick backoff
        WireGraphConfig cfg = new WireGraphConfig(4096, 2, 2, 4, 20, 32);
        WireGraphEngine engine = new WireGraphEngine(host, cfg);

        // Chunk A (0,0): 4 nodes scheduled every tick -> trips budget of 2
        long chunkA = new GridPos(0, 64, 0).chunkKey();
        for (int i = 0; i < 4; i++) {
            GridPos p = new GridPos(i, 64, 0);
            host.put(p, new TestNode("add"), engine);
        }

        // Chunk B (32,0): 1 clean node
        GridPos cleanPos = new GridPos(32, 64, 0);
        long chunkB = cleanPos.chunkKey();
        TestNode cleanNode = new TestNode("add");
        host.put(cleanPos, cleanNode, engine);

        // Run 2 ticks to trigger throttle strike threshold on Chunk A
        for (int t = 1; t <= 2; t++) {
            host.tick = t;
            for (int i = 0; i < 4; i++) {
                engine.scheduleDirty(new GridPos(i, 64, 0));
            }
            engine.scheduleDirty(cleanPos);
            engine.tick();
        }

        assertTrue(engine.isScopeThrottled(chunkA));
        assertFalse(engine.isScopeThrottled(chunkB));

        // On non-multiple-of-4 tick, clean chunk B still evaluates immediately while chunk A is throttled
        int cleanBefore = cleanNode.evalCount;
        host.tick = 3;
        engine.scheduleDirty(cleanPos);
        engine.tick();
        assertEquals(cleanBefore + 1, cleanNode.evalCount);
    }

    @Test
    void lazySweeperCleansUpUnloadedSubscribersAndFanOutCapEnforced() {
        MockHost host = new MockHost();
        WireGraphConfig cfg = new WireGraphConfig(4096, 128, 3, 4, 40, 2); // fan-out cap = 2
        WireGraphEngine engine = new WireGraphEngine(host, cfg);

        GridPos pSrc = new GridPos(0, 64, 0);
        host.put(pSrc, new TestNode("add"), engine);

        GridPos r1 = new GridPos(1, 64, 0);
        GridPos r2 = new GridPos(2, 64, 0);
        GridPos r3 = new GridPos(3, 64, 0);

        TestNode n1 = new TestNode("add");
        n1.conns.put("A", WireConnection.local(r1, pSrc, "Out", 0xFFFFFF));
        host.put(r1, n1, engine);

        TestNode n2 = new TestNode("add");
        n2.conns.put("A", WireConnection.local(r2, pSrc, "Out", 0xFFFFFF));
        host.put(r2, n2, engine);

        assertFalse(engine.canAddSubscriber(pSrc, "Out", r3, "A"));
        assertTrue(engine.canAddSubscriber(pSrc, "Out", r1, "A")); // replacing existing slot is allowed

        // Unload r1 and r2, sweep removes dead reverse-index entries completely
        host.unloaded.add(r1);
        host.unloaded.add(r2);
        int removed = engine.sweepStaleEntries(16);
        assertEquals(2, removed);
        assertEquals(0, engine.getReverseIndexSourceCount());
    }
}
