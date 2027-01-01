package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.graph.WireGraphConfig;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.graph.WireGraphHost;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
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
        final Map<NodeAddr, TestNode> nodes = new HashMap<>();
        final Set<GridPos> unloaded = new HashSet<>();
        final Map<NodeAddr, List<String>> prunedLog = new HashMap<>();

        void put(GridPos pos, TestNode node, WireGraphEngine engine) {
            put(NodeAddr.of(pos), node, engine);
        }

        void put(NodeAddr addr, TestNode node, WireGraphEngine engine) {
            nodes.put(addr, node);
            engine.registerNode(addr, node);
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
        public WireNode getNode(NodeAddr addr) {
            return unloaded.contains(addr.pos()) ? null : nodes.get(addr);
        }

        @Override
        public void markNodeChanged(NodeAddr addr) {}

        @Override
        public void pruneConnection(NodeAddr receiverAddr, String inputPortId) {
            TestNode n = nodes.get(receiverAddr);
            if (n != null) {
                n.conns.remove(inputPortId);
            }
            prunedLog.computeIfAbsent(receiverAddr, ignored -> new java.util.ArrayList<>()).add(inputPortId);
        }

        @Override
        public void updateConnection(NodeAddr receiverAddr, String inputPortId, WireConnection updated) {
            TestNode n = nodes.get(receiverAddr);
            if (n != null) {
                n.conns.put(inputPortId, updated);
            }
        }

        @Override
        public int getSlotCount(GridPos pos) {
            int max = 0;
            for (NodeAddr addr : nodes.keySet()) {
                if (addr.pos().equals(pos)) {
                    max = Math.max(max, addr.slot() + 1);
                }
            }
            return Math.max(1, max);
        }

        void moveBlock(GridPos oldPos, GridPos newPos) {
            Map<NodeAddr, TestNode> relocated = new HashMap<>();
            nodes.entrySet().removeIf(e -> {
                if (e.getKey().pos().equals(oldPos)) {
                    relocated.put(NodeAddr.of(newPos, e.getKey().slot()), e.getValue());
                    return true;
                }
                return false;
            });
            nodes.putAll(relocated);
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

        assertEquals(18.0, sink.getOutputValue("Out").asNumber(), 1e-9);
        assertEquals(1, sink.evalCount);
    }

    @Test
    void multiSlotSameBlockAndExternalGatesPropagateCleanly() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos sharedBlock = new GridPos(10, 64, 10);
        NodeAddr slot0 = NodeAddr.of(sharedBlock, 0);
        NodeAddr slot1 = NodeAddr.of(sharedBlock, 1);
        NodeAddr slot2 = NodeAddr.of(sharedBlock, 2);
        NodeAddr external = NodeAddr.of(new GridPos(12, 64, 10), 0);

        // Slot 0: 7 + 3 = 10
        TestNode g0 = new TestNode("add");
        g0.constants.put("A", WireValue.ofNumber(7));
        g0.constants.put("B", WireValue.ofNumber(3));

        // Slot 1 (same block): slot0 * 4 = 40
        TestNode g1 = new TestNode("multiply");
        g1.constants.put("B", WireValue.ofNumber(4));
        g1.conns.put("A", WireConnection.local(slot1, slot0, "Out", 0xFFFFFF));

        // Slot 2 (same block): slot1 + slot0 = 50
        TestNode g2 = new TestNode("add");
        g2.conns.put("A", WireConnection.local(slot2, slot1, "Out", 0xFFFFFF));
        g2.conns.put("B", WireConnection.local(slot2, slot0, "Out", 0xFFFFFF));

        // External block wired from slot 2 of sharedBlock: 50 + 5 = 55
        TestNode ext = new TestNode("add");
        ext.constants.put("B", WireValue.ofNumber(5));
        ext.conns.put("A", WireConnection.local(external, slot2, "Out", 0xFFFFFF));

        host.put(slot0, g0, engine);
        host.put(slot1, g1, engine);
        host.put(slot2, g2, engine);
        host.put(external, ext, engine);

        engine.scheduleDirty(slot0);
        engine.tick();

        assertEquals(10.0, g0.getOutputValue("Out").asNumber(), 1e-9);
        assertEquals(40.0, g1.getOutputValue("Out").asNumber(), 1e-9);
        assertEquals(50.0, g2.getOutputValue("Out").asNumber(), 1e-9);
        assertEquals(55.0, ext.getOutputValue("Out").asNumber(), 1e-9);
        // Same-block wires keep sourceOffset = (0,0,0) with distinct sourceSlot
        assertEquals(GridPos.ZERO, g1.conns.get("A").sourceOffset());
        assertEquals(0, g1.conns.get("A").sourceSlot());
        assertEquals(2, ext.conns.get("A").sourceSlot());
    }

    @Test
    void fullNineSlotThreeByThreeBlockChainPropagatesCleanly() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos board = new GridPos(20, 64, 20);
        TestNode[] chips = new TestNode[9];
        for (int s = 0; s < 9; s++) {
            chips[s] = new TestNode("add");
            chips[s].constants.put("B", WireValue.ofNumber(1));
            if (s == 0) {
                chips[s].constants.put("A", WireValue.ofNumber(1));
            } else {
                chips[s].conns.put("A", WireConnection.local(
                        NodeAddr.of(board, s), NodeAddr.of(board, s - 1), "Out", 0xF59E0B));
            }
            host.put(NodeAddr.of(board, s), chips[s], engine);
        }

        engine.scheduleDirty(NodeAddr.of(board, 0));
        engine.tick();

        // Slot 0 = 2, Slot 1 = 3, ..., Slot 8 = 10 all in 1 tick on the exact same blockspace!
        for (int s = 0; s < 9; s++) {
            assertEquals(s + 2.0, chips[s].getOutputValue("Out").asNumber(), 1e-9);
        }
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
        GridPos pDst = new GridPos(32, 64, 0);

        TestNode src = new TestNode("add");
        src.constants.put("A", WireValue.ofNumber(42));

        TestNode dst = new TestNode("add");
        dst.conns.put("A", WireConnection.local(pDst, pSrc, "Out", 0xFFFFFF));

        host.put(pSrc, src, engine);
        host.put(pDst, dst, engine);

        engine.scheduleDirty(pSrc);
        engine.tick();
        assertEquals(42.0, dst.getOutputValue("Out").asNumber(), 1e-9);

        host.unloaded.add(pSrc);
        host.tick++;
        engine.scheduleDirty(pDst);
        engine.tick();
        assertEquals(42.0, dst.getOutputValue("Out").asNumber(), 1e-9);
        assertTrue(dst.conns.containsKey("A"));

        host.unloaded.remove(pSrc);
        host.nodes.remove(NodeAddr.of(pSrc));
        host.tick++;
        engine.scheduleDirty(pDst);
        engine.tick();
        assertFalse(dst.conns.containsKey("A"));
        assertEquals(0.0, dst.getOutputValue("Out").asNumber(), 1e-9);
    }

    @Test
    void perChunkBudgetThrottlesOffendingChunkOnly() {
        MockHost host = new MockHost();
        WireGraphConfig cfg = new WireGraphConfig(4096, 2, 2, 4, 20, 32);
        WireGraphEngine engine = new WireGraphEngine(host, cfg);

        long chunkA = new GridPos(0, 64, 0).chunkKey();
        for (int i = 0; i < 4; i++) {
            GridPos p = new GridPos(i, 64, 0);
            host.put(p, new TestNode("add"), engine);
        }

        GridPos cleanPos = new GridPos(32, 64, 0);
        long chunkB = cleanPos.chunkKey();
        TestNode cleanNode = new TestNode("add");
        host.put(cleanPos, cleanNode, engine);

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

        int cleanBefore = cleanNode.evalCount;
        host.tick = 3;
        engine.scheduleDirty(cleanPos);
        engine.tick();
        assertEquals(cleanBefore + 1, cleanNode.evalCount);
    }

    @Test
    void lazySweeperCleansUpUnloadedSubscribersAndFanOutCapEnforced() {
        MockHost host = new MockHost();
        WireGraphConfig cfg = new WireGraphConfig(4096, 128, 3, 4, 40, 2);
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
        assertTrue(engine.canAddSubscriber(pSrc, "Out", r1, "A"));

        host.unloaded.add(r1);
        host.unloaded.add(r2);
        int removed = engine.sweepStaleEntries(16);
        assertEquals(2, removed);
        assertEquals(0, engine.getReverseIndexSourceCount());
    }

    @Test
    void asymmetricDiamondEvaluatesSinkOnceRegardlessOfRegistrationOrder() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        // Asymmetric diamond: A -> D (1 hop) AND A -> B -> C -> D (3 hops)
        // Register D BEFORE B and C so FIFO BFS would evaluate D prematurely with stale C.
        GridPos pA = new GridPos(0, 64, 0);
        GridPos pB = new GridPos(1, 64, 0);
        GridPos pC = new GridPos(2, 64, 0);
        GridPos pD = new GridPos(3, 64, 0);

        TestNode a = new TestNode("add");
        a.constants.put("A", WireValue.ofNumber(5));

        TestNode b = new TestNode("multiply");
        b.constants.put("B", WireValue.ofNumber(2)); // 5 * 2 = 10
        b.conns.put("A", WireConnection.local(pB, pA, "Out", 0xFFFFFF));

        TestNode c = new TestNode("add");
        c.constants.put("B", WireValue.ofNumber(3)); // 10 + 3 = 13
        c.conns.put("A", WireConnection.local(pC, pB, "Out", 0xFFFFFF));

        TestNode d = new TestNode("add"); // A (5) + C (13) = 18
        d.conns.put("A", WireConnection.local(pD, pA, "Out", 0xFFFFFF));
        d.conns.put("B", WireConnection.local(pD, pC, "Out", 0xFFFFFF));

        // Worst-case registration order: sink D registered before B and C
        host.put(pA, a, engine);
        host.put(pD, d, engine);
        host.put(pC, c, engine);
        host.put(pB, b, engine);

        engine.scheduleDirty(pA);
        engine.tick();

        assertEquals(18.0, d.getOutputValue("Out").asNumber(), 1e-9);
        assertEquals(1, d.evalCount, "Sink D must evaluate exactly once with fresh A and C");
        assertFalse(engine.wasDeferredForCycle(pD), "Acyclic sink D must not be falsely flagged as a cycle");
    }

    @Test
    void multiSlotSameBlockIsIndependentOfRegistrationOrder() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos board = new GridPos(10, 64, 10);
        NodeAddr slot0 = NodeAddr.of(board, 0);
        NodeAddr slot1 = NodeAddr.of(board, 1);
        NodeAddr slot2 = NodeAddr.of(board, 2);

        // slot0 = 10; slot1 = slot0 * 4 = 40; slot2 = slot0 + slot1 = 50
        TestNode g0 = new TestNode("add");
        g0.constants.put("A", WireValue.ofNumber(10));

        TestNode g1 = new TestNode("multiply");
        g1.constants.put("B", WireValue.ofNumber(4));
        g1.conns.put("A", WireConnection.local(slot1, slot0, "Out", 0xFFFFFF));

        TestNode g2 = new TestNode("add");
        g2.conns.put("A", WireConnection.local(slot2, slot0, "Out", 0xFFFFFF));
        g2.conns.put("B", WireConnection.local(slot2, slot1, "Out", 0xFFFFFF));

        // Register slot2 BEFORE slot1 (reversing the order in multiSlotSameBlockAndExternalGatesPropagatesCleanly)
        host.put(slot2, g2, engine);
        host.put(slot1, g1, engine);
        host.put(slot0, g0, engine);

        engine.scheduleDirty(slot0);
        engine.tick();

        assertEquals(50.0, g2.getOutputValue("Out").asNumber(), 1e-9);
        assertEquals(1, g2.evalCount);
        assertFalse(engine.wasDeferredForCycle(slot2));
    }

    @Test
    void cycleFeedingDownstreamDiamondDefersCycleAndEvaluatesSinkOnce() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        // Give sink T smaller coordinates than A, B, C to verify SCC ordering never lets T jump ahead
        GridPos pT = new GridPos(0, 64, 0);
        GridPos pS = new GridPos(1, 64, 0);
        GridPos pA = new GridPos(2, 64, 0);
        GridPos pB = new GridPos(3, 64, 0);
        GridPos pC = new GridPos(4, 64, 0);

        // S = 2; A = S + B; B = A + 1; C = B * 10; T = S + C
        TestNode s = new TestNode("add");
        s.constants.put("A", WireValue.ofNumber(2));

        TestNode a = new TestNode("add");
        a.conns.put("A", WireConnection.local(pA, pS, "Out", 0xFFFFFF));
        a.conns.put("B", WireConnection.local(pA, pB, "Out", 0xFFFFFF));

        TestNode b = new TestNode("add");
        b.constants.put("B", WireValue.ofNumber(1));
        b.conns.put("A", WireConnection.local(pB, pA, "Out", 0xFFFFFF));

        TestNode c = new TestNode("multiply");
        c.constants.put("B", WireValue.ofNumber(10));
        c.conns.put("A", WireConnection.local(pC, pB, "Out", 0xFFFFFF));

        TestNode t = new TestNode("add");
        t.conns.put("A", WireConnection.local(pT, pS, "Out", 0xFFFFFF));
        t.conns.put("B", WireConnection.local(pT, pC, "Out", 0xFFFFFF));

        host.put(pT, t, engine);
        host.put(pC, c, engine);
        host.put(pB, b, engine);
        host.put(pA, a, engine);
        host.put(pS, s, engine);

        engine.scheduleDirty(pS);
        engine.tick();

        // Tick 1: S=2 -> A=2+0=2 -> B=2+1=3 (defers A to tick 2) -> C=3*10=30 -> T=2+30=32
        assertEquals(32.0, t.getOutputValue("Out").asNumber(), 1e-9);
        assertEquals(1, t.evalCount);
        assertTrue(engine.wasDeferredForCycle(pA));
        assertFalse(engine.wasDeferredForCycle(pT));
    }

    @Test
    void chunkUnloadDoesNotPruneCrossChunkWireAndFreezesPidUntilReload() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos pSrc = new GridPos(0, 64, 0);
        GridPos pPid = new GridPos(32, 64, 0);

        TestNode src = new TestNode("add");
        src.constants.put("A", WireValue.ofNumber(10));

        TestNode pid = new TestNode("pid_controller");
        pid.constants.put("Setpoint", WireValue.ofNumber(50));
        pid.constants.put("Kp", WireValue.ofNumber(1));
        pid.constants.put("Ki", WireValue.ofNumber(2));
        pid.constants.put("OutMin", WireValue.ofNumber(-200));
        pid.constants.put("OutMax", WireValue.ofNumber(200));
        pid.conns.put("Process", WireConnection.local(pPid, pSrc, "Out", 0xFFFFFF));

        host.put(pSrc, src, engine);
        host.put(pPid, pid, engine);

        engine.scheduleDirty(pSrc);
        engine.tick(); // tick 1
        host.tick++;
        engine.tick(); // tick 2

        assertTrue(pid.getOutputValue("LinkValid").asBoolean());
        double integralBeforeUnload = pid.getOutputValue("Integral").asNumber();
        assertTrue(integralBeforeUnload > 0.0);

        // Simulate chunk unload: unloadNode defers downstream notification to next tick (so no same-tick false prune!)
        engine.unloadNode(pSrc);
        host.unloaded.add(pSrc);

        host.tick++; // tick 3: PID evaluates once, sees unloaded source, drops LinkValid, freezes integral, and sleeps
        engine.tick();
        assertTrue(pid.conns.containsKey("Process"), "Cross-chunk wire must NOT be pruned on chunk unload");
        assertFalse(pid.getOutputValue("LinkValid").asBoolean(), "LinkValid must report 0 while source chunk is unloaded");
        assertEquals(integralBeforeUnload, pid.getOutputValue("Integral").asNumber(), 1e-9);

        // Ticks 4..8: PID stays asleep at 0 evaluations while remote chunk stays unloaded
        int evalsWhileUnloaded = pid.evalCount;
        for (int i = 0; i < 5; i++) {
            host.tick++;
            assertEquals(0, engine.tick());
        }
        assertEquals(evalsWhileUnloaded, pid.evalCount);

        // Simulate chunk reload: re-register source, notify outputs changed -> PID wakes up immediately!
        host.unloaded.remove(pSrc);
        src.constants.put("A", WireValue.ofNumber(40));
        engine.registerNode(pSrc, src);
        engine.scheduleDirty(pSrc);
        engine.notifyOutputsChanged(pSrc);

        host.tick++;
        engine.tick();
        assertTrue(pid.getOutputValue("LinkValid").asBoolean(), "LinkValid must recover to 1 on chunk reload");
        assertEquals(10.0, pid.getOutputValue("Error").asNumber(), 1e-9);
    }

    @Test
    void notifyBlockMovedShiftsSourceAndReceiverOffsetsAndPreservesLiveSignals() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos pSrc = new GridPos(0, 64, 0);
        GridPos pDst = new GridPos(4, 64, 0);

        TestNode src = new TestNode("add");
        src.constants.put("A", WireValue.ofNumber(7));

        TestNode dst = new TestNode("multiply");
        dst.constants.put("B", WireValue.ofNumber(3));
        dst.conns.put("A", WireConnection.local(pDst, pSrc, "Out", 0xD9A441));

        host.put(pSrc, src, engine);
        host.put(pDst, dst, engine);

        engine.scheduleDirty(pSrc);
        engine.tick();
        assertEquals(21.0, dst.getOutputValue("Out").asNumber(), 1e-9);

        // 1. Move source block from (0,64,0) -> (0,64,5): stationary receiver updates its sourceOffset
        GridPos pSrcMoved = new GridPos(0, 64, 5);
        host.moveBlock(pSrc, pSrcMoved);
        assertEquals(1, engine.notifyBlockMoved(pSrc, pSrcMoved));
        assertEquals(new GridPos(-4, 0, 5), dst.conns.get("A").sourceOffset());

        src.constants.put("A", WireValue.ofNumber(10));
        engine.scheduleDirty(pSrcMoved);
        host.tick++;
        engine.tick();
        assertEquals(30.0, dst.getOutputValue("Out").asNumber(), 1e-9);

        // 2. Move receiver block from (4,64,0) -> (6,65,2): receiver updates its own sourceOffset
        GridPos pDstMoved = new GridPos(6, 65, 2);
        host.moveBlock(pDst, pDstMoved);
        assertEquals(1, engine.notifyBlockMoved(pDst, pDstMoved));
        assertEquals(new GridPos(-6, -1, 3), dst.conns.get("A").sourceOffset());

        src.constants.put("A", WireValue.ofNumber(11));
        engine.scheduleDirty(pSrcMoved);
        host.tick++;
        engine.tick();
        assertEquals(33.0, dst.getOutputValue("Out").asNumber(), 1e-9);
    }

    @Test
    void notifyBlocksMovedPreservesRelativeOffsetForCoMovedStructure() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos pSrc = new GridPos(2, 64, 2);
        GridPos pDst = new GridPos(5, 64, 2);

        TestNode src = new TestNode("add");
        src.constants.put("A", WireValue.ofNumber(4));

        TestNode dst = new TestNode("add");
        dst.constants.put("B", WireValue.ofNumber(1));
        dst.conns.put("A", WireConnection.local(pDst, pSrc, "Out", 0xD9A441));

        host.put(pSrc, src, engine);
        host.put(pDst, dst, engine);

        // Shift both blocks together by (+10, 0, -5)
        GridPos pSrc2 = new GridPos(12, 64, -3);
        GridPos pDst2 = new GridPos(15, 64, -3);
        host.moveBlock(pSrc, pSrc2);
        host.moveBlock(pDst, pDst2);
        assertEquals(0, engine.notifyBlocksMoved(Map.of(pSrc, pSrc2, pDst, pDst2)));
        assertEquals(new GridPos(-3, 0, 0), dst.conns.get("A").sourceOffset());

        engine.scheduleDirty(pSrc2);
        engine.tick();
        assertEquals(5.0, dst.getOutputValue("Out").asNumber(), 1e-9);
    }

    @Test
    void overstretchedWireStaysAttachedInactiveAndResumesWhenMovedBackInRange() {
        MockHost host = new MockHost();
        WireGraphConfig shortSpanCfg = new WireGraphConfig(4096, 128, 3, 4, 40, 32, 16.0);
        WireGraphEngine engine = new WireGraphEngine(host, shortSpanCfg);

        GridPos pSrc = new GridPos(0, 64, 0);
        GridPos pDst = new GridPos(4, 64, 0);

        TestNode src = new TestNode("add");
        src.constants.put("A", WireValue.ofNumber(50));

        TestNode dst = new TestNode("add");
        dst.constants.put("B", WireValue.ofNumber(5));
        dst.conns.put("A", WireConnection.local(pDst, pSrc, "Out", 0xD9A441));

        host.put(pSrc, src, engine);
        host.put(pDst, dst, engine);

        engine.scheduleDirty(pSrc);
        engine.tick();
        assertEquals(55.0, dst.getOutputValue("Out").asNumber(), 1e-9);

        // Move receiver 25 blocks away (exceeds 16-block maxLocalWireLength): wire must NOT snap/prune,
        // and input A becomes inactive (falls back to 0, leaving B=5)
        GridPos pFar = new GridPos(25, 64, 0);
        host.moveBlock(pDst, pFar);
        engine.notifyBlockMoved(pDst, pFar);
        host.tick++;
        engine.tick();

        assertTrue(dst.conns.containsKey("A"), "Over-stretched wire must NOT auto-snap");
        assertTrue(dst.conns.get("A").isOverstretched(pFar, 16.0));
        assertEquals(5.0, dst.getOutputValue("Out").asNumber(), 1e-9);

        // Move receiver back within 10 blocks: live signal resumes automatically!
        GridPos pNear = new GridPos(10, 64, 0);
        host.moveBlock(pFar, pNear);
        engine.notifyBlockMoved(pFar, pNear);
        host.tick++;
        engine.tick();

        assertFalse(dst.conns.get("A").isOverstretched(pNear, 16.0));
        assertEquals(55.0, dst.getOutputValue("Out").asNumber(), 1e-9);
    }

    @Test
    void schematicannonPendingConnectionBufferHoldsWireUntilPartnerLayerPrints() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos pLowerReceiver = new GridPos(0, 64, 0);
        GridPos pUpperSource = new GridPos(0, 66, 0);

        // Layer Y=64 prints FIRST: receiver already has NBT connection pointing up to Y=66 (still air!)
        TestNode recv = new TestNode("multiply");
        recv.constants.put("B", WireValue.ofNumber(2));
        recv.conns.put("A", WireConnection.local(pLowerReceiver, pUpperSource, "Out", 0xD9A441));

        host.nodes.put(NodeAddr.of(pLowerReceiver), recv);
        engine.registerNodeWithGrace(NodeAddr.of(pLowerReceiver), recv, 200L);
        engine.scheduleDirty(pLowerReceiver);
        engine.tick(); // tick 1: source is null, but grace holds the wire without pruning!

        assertTrue(recv.conns.containsKey("A"), "Pending connection buffer must hold wire during Schematicannon print");
        assertEquals(0.0, recv.getOutputValue("Out").asNumber(), 1e-9);

        // 50 ticks later, Layer Y=66 prints: source loads & notifies subscribers -> wire snaps live immediately!
        host.tick = 51;
        TestNode src = new TestNode("add");
        src.constants.put("A", WireValue.ofNumber(15));
        host.nodes.put(NodeAddr.of(pUpperSource), src);
        engine.registerNodeWithGrace(NodeAddr.of(pUpperSource), src, 200L);
        engine.scheduleDirty(pUpperSource);
        engine.notifyOutputsChanged(pUpperSource);
        engine.tick();

        assertEquals(30.0, recv.getOutputValue("Out").asNumber(), 1e-9);

        // Normal block break (unregisterNode) STILL prunes immediately with zero grace delay!
        host.nodes.remove(NodeAddr.of(pUpperSource));
        engine.unregisterNode(pUpperSource);
        host.tick = 52;
        engine.tick();
        assertFalse(recv.conns.containsKey("A"), "Explicit block removal must prune broken wires immediately");
    }

    @Test
    void pendingConnectionBufferPrunesOnceGraceWindowExpiresIfPartnerNeverArrives() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos pRecv = new GridPos(0, 64, 0);
        GridPos pMissing = new GridPos(0, 66, 0);

        TestNode recv = new TestNode("add");
        recv.conns.put("A", WireConnection.local(pRecv, pMissing, "Out", 0xD9A441));
        host.nodes.put(NodeAddr.of(pRecv), recv);
        engine.registerNodeWithGrace(NodeAddr.of(pRecv), recv, 20L);
        engine.scheduleDirty(pRecv);
        engine.tick(); // tick 1 (within grace)
        assertTrue(recv.conns.containsKey("A"));

        // After grace expires (tick 25 >= 21), next evaluation prunes the orphaned wire
        host.tick = 25;
        engine.scheduleDirty(pRecv);
        engine.tick();
        assertFalse(recv.conns.containsKey("A"), "Orphaned pending wire should prune after grace window expires");
    }

    @Test
    void slicedSweepAcrossMoreThan64SourcesSurvivesMidSweepGraphMutations() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        for (int i = 0; i < 80; i++) {
            GridPos srcPos = new GridPos(i * 2, 64, 0);
            GridPos recvPos = new GridPos(i * 2 + 1, 64, 0);
            TestNode src = new TestNode("add");
            TestNode recv = new TestNode("add");
            recv.conns.put("A", WireConnection.local(recvPos, srcPos, "Out", 0xFFFFFF));
            host.put(srcPos, src, engine);
            host.put(recvPos, recv, engine);
        }
        assertEquals(80, engine.getReverseIndexSourceCount());

        for (int i = 0; i < 10; i++) {
            host.unloaded.add(new GridPos(i * 2 + 1, 64, 0));
        }
        for (int i = 70; i < 80; i++) {
            host.unloaded.add(new GridPos(i * 2 + 1, 64, 0));
        }

        // First slice leaves the sweep cursor mid-iteration across the 80 sources
        int removedFirst = engine.sweepStaleEntries(64);

        // Mutate the graph mid-sweep: add a brand-new pair and unregister a middle source
        GridPos src99 = new GridPos(300, 64, 0);
        GridPos recv99 = new GridPos(301, 64, 0);
        TestNode nSrc99 = new TestNode("add");
        nSrc99.constants.put("A", WireValue.ofNumber(42));
        TestNode nRecv99 = new TestNode("add");
        nRecv99.conns.put("A", WireConnection.local(recv99, src99, "Out", 0xFFFFFF));
        host.put(src99, nSrc99, engine);
        host.put(recv99, nRecv99, engine);
        engine.unregisterNode(new GridPos(40, 64, 0));

        int removedSecond = assertDoesNotThrow(() -> engine.sweepStaleEntries(64));
        int removedThird = assertDoesNotThrow(() -> engine.sweepStaleEntries(64));
        assertEquals(20, removedFirst + removedSecond + removedThird);

        engine.scheduleDirty(src99);
        engine.tick();
        assertEquals(42.0, nRecv99.getOutputValue("Out").asNumber(), 1e-9);
    }

    @Test
    void previouslyBrokenCoordinateDoesNotDefeatFutureSchematicannonGraceWindow() {
        MockHost host = new MockHost();
        WireGraphEngine engine = new WireGraphEngine(host, WireGraphConfig.DEFAULT);

        GridPos pSrc = new GridPos(0, 66, 0);
        GridPos pRecv = new GridPos(0, 64, 0);

        host.tick = 10;
        TestNode oldSrc = new TestNode("add");
        TestNode oldRecv = new TestNode("add");
        oldRecv.conns.put("A", WireConnection.local(pRecv, pSrc, "Out", 0xD9A441));
        host.put(pSrc, oldSrc, engine);
        host.put(pRecv, oldRecv, engine);

        host.nodes.clear();
        engine.unregisterNode(pSrc);
        engine.unregisterNode(pRecv);

        host.tick = 100;
        TestNode newRecv = new TestNode("add");
        newRecv.conns.put("A", WireConnection.local(pRecv, pSrc, "Out", 0xD9A441));
        host.nodes.put(NodeAddr.of(pRecv), newRecv);
        engine.registerNodeWithGrace(NodeAddr.of(pRecv), newRecv, 200L);
        engine.scheduleDirty(pRecv);
        engine.tick();

        assertTrue(newRecv.conns.containsKey("A"),
                "Historical removal at the same coordinate must not defeat a later Schematicannon grace window");
    }
}
