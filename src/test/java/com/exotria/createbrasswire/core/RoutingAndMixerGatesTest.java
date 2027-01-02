package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for the Priority 3 Routing, Mixing, Timing, Quaternion &amp; Bitmask
 * Micro-Gate Pack ({@code RoutingAndMixerGates}) and 1-wire {@code Angles (Vec3)} quaternion inputs.
 */
class RoutingAndMixerGatesTest {

    private static Map<String, WireValue> evalWithDefaults(
            String gateId,
            Map<String, WireValue> inputs,
            Set<String> unloadedPorts,
            GateState state,
            long tick,
            AtomicBoolean nextTickFlag
    ) {
        WireGateOp op = GateRegistry.get(gateId);
        Map<String, WireValue> out = new LinkedHashMap<>();
        WireEvaluationContext wireCtx = new WireEvaluationContext() {
            @Override
            public long currentTick() {
                return tick;
            }

            @Override
            public WireValue getInput(String inputPortId) {
                if (inputs.containsKey(inputPortId)) {
                    return inputs.get(inputPortId);
                }
                for (PortSpec spec : op.ports()) {
                    if (spec.id().equals(inputPortId)) {
                        return spec.defaultValue();
                    }
                }
                return WireValue.ZERO;
            }

            @Override
            public boolean isConnected(String inputPortId) {
                return inputs.containsKey(inputPortId);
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
                if (nextTickFlag != null) {
                    nextTickFlag.set(true);
                }
            }
        };
        op.evaluate(new GateEvalContext(wireCtx, state, out, 200, 1024));
        return out;
    }

    private static Map<String, WireValue> eval(String gateId, Map<String, WireValue> inputs, GateState state, long tick) {
        return evalWithDefaults(gateId, inputs, Set.of(), state, tick, new AtomicBoolean());
    }

    @Test
    void allPackGatesRegisteredWithExpectedTiers() {
        for (String id : List.of(
                "priority_arbiter", "signal_check", "string_split", "debounce_filter",
                "synchronizer", "signal_blocker", "multi_stats", "quat_compose",
                "bit_unpack", "bit_pack"
        )) {
            assertTrue(GateRegistry.contains(id), "Missing gate: " + id);
            assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate(id), "Expected Tier 1 for " + id);
        }
        assertTrue(GateRegistry.contains("control_mixer"));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForGate("control_mixer"));
    }

    @Test
    void priorityArbiterSelectsHighestPriorityActiveRequester() {
        GateState st = new GateState();
        var r1 = eval("priority_arbiter", Map.of(
                "Val_1", WireValue.ofString("EMERGENCY"), "Req_1", WireValue.ZERO,
                "Val_2", WireValue.ofString("PILOT"), "Req_2", WireValue.ONE,
                "Val_3", WireValue.ofString("AUTOPILOT"), "Req_3", WireValue.ONE,
                "Fallback", WireValue.ofString("IDLE")
        ), st, 1);
        assertEquals("PILOT", r1.get("Out").asString());
        assertEquals(2.0, r1.get("WinnerIndex").asNumber(), 1e-9);
        assertEquals(0.0, r1.get("Granted_1").asNumber(), 1e-9);
        assertEquals(1.0, r1.get("Granted_2").asNumber(), 1e-9);
        assertEquals(0.0, r1.get("Granted_3").asNumber(), 1e-9);

        // Emergency preempts Pilot
        var r2 = eval("priority_arbiter", Map.of(
                "Val_1", WireValue.ofString("EMERGENCY"), "Req_1", WireValue.ONE,
                "Val_2", WireValue.ofString("PILOT"), "Req_2", WireValue.ONE
        ), st, 2);
        assertEquals("EMERGENCY", r2.get("Out").asString());
        assertEquals(1.0, r2.get("WinnerIndex").asNumber(), 1e-9);

        // No requester -> Fallback
        var r3 = eval("priority_arbiter", Map.of("Fallback", WireValue.ofString("IDLE")), st, 3);
        assertEquals("IDLE", r3.get("Out").asString());
        assertEquals(0.0, r3.get("WinnerIndex").asNumber(), 1e-9);
    }

    @Test
    void signalCheckAndStringSplitMatchRangesGlobsSafeRegexAndRejectReDoS() {
        GateState st = new GateState();
        // Numeric range match
        var rangeHit = eval("signal_check", Map.of(
                "In", WireValue.ofNumber(42),
                "Pattern", WireValue.ofString("10..50"),
                "TrueValue", WireValue.ofString("SAFE"),
                "FalseValue", WireValue.ofString("WARN")
        ), st, 1);
        assertEquals(1.0, rangeHit.get("Matched").asNumber(), 1e-9);
        assertEquals("SAFE", rangeHit.get("Out").asString());

        // Glob with captures
        var globHit = eval("signal_check", Map.of(
                "In", WireValue.ofString("Express-North-04"),
                "Pattern", WireValue.ofString("Express-*-*"),
                "TrueValue", WireValue.ONE,
                "FalseValue", WireValue.ZERO
        ), st, 2);
        assertEquals(1.0, globHit.get("Matched").asNumber(), 1e-9);
        assertEquals("North", globHit.get("Cap1").asString());
        assertEquals("04", globHit.get("Cap2").asString());

        // Safe bounded regex with capture group
        var reHit = eval("signal_check", Map.of(
                "In", WireValue.ofString("Bay 7"),
                "Pattern", WireValue.ofString("re:Bay (\\d+)")
        ), st, 3);
        assertEquals(1.0, reHit.get("Matched").asNumber(), 1e-9);
        assertEquals("7", reHit.get("Cap1").asString());

        // Catastrophic nested-quantifier regex rejected safely without hanging
        var redos = eval("signal_check", Map.of(
                "In", WireValue.ofString("aaaaaaaaaaaaaaaaaaaaaaaaaaaa!"),
                "Pattern", WireValue.ofString("re:(a+)+$")
        ), st, 4);
        assertEquals(0.0, redos.get("Matched").asNumber(), 1e-9);

        // String Split
        var split = eval("string_split", Map.of(
                "In", WireValue.ofString(" Alpha , Beta , Gamma "),
                "Delimiter", WireValue.ofString(",")
        ), st, 5);
        assertEquals(3.0, split.get("Count").asNumber(), 1e-9);
        assertEquals("Alpha", split.get("Part_1").asString());
        assertEquals("Beta", split.get("Part_2").asString());
        assertEquals("Gamma", split.get("Part_3").asString());
        assertEquals("", split.get("Part_4").asString());
    }

    @Test
    void debounceFilterSynchronizerAndSignalBlockerBehaveDeterministically() {
        // 1. Debounce: requires 4 continuous ticks; resets on dip; freezes across unloaded chunks; 0 idle ticks once settled
        GateState db = new GateState();
        AtomicBoolean req = new AtomicBoolean();
        var d0 = evalWithDefaults("debounce_filter", Map.of("In", WireValue.ONE, "HoldTicks", WireValue.ofNumber(4)), Set.of(), db, 10, req);
        assertEquals(0.0, d0.get("Out").asNumber(), 1e-9);
        assertTrue(req.get());

        // Freeze while unloaded for 20 ticks -> progress must NOT jump
        req.set(false);
        var dFrozen = evalWithDefaults("debounce_filter", Map.of("In", WireValue.ONE, "HoldTicks", WireValue.ofNumber(4)), Set.of("In"), db, 30, req);
        assertEquals(0.0, dFrozen.get("Out").asNumber(), 1e-9);
        assertFalse(req.get());

        // Resume at tick 34 (4 ticks after tick 30) -> activates and stops requesting ticks
        req.set(false);
        var dDone = evalWithDefaults("debounce_filter", Map.of("In", WireValue.ONE, "HoldTicks", WireValue.ofNumber(4)), Set.of(), db, 34, req);
        assertEquals(1.0, dDone.get("Out").asNumber(), 1e-9);
        assertEquals(1.0, dDone.get("Progress").asNumber(), 1e-9);
        assertFalse(req.get(), "Settled debounce must sleep at 0 idle TPS");

        // 2. Synchronizer: In_1 and In_2 connected, fire out of order -> single 1-tick pulse then auto-reset
        GateState sync = new GateState();
        var s1 = eval("synchronizer", Map.of("In_1", WireValue.ONE, "In_2", WireValue.ZERO), sync, 1);
        assertEquals(0.0, s1.get("Out").asNumber(), 1e-9);
        assertEquals(1.0, s1.get("ReadyCount").asNumber(), 1e-9);

        var s2 = eval("synchronizer", Map.of("In_1", WireValue.ZERO, "In_2", WireValue.ONE), sync, 2);
        assertEquals(1.0, s2.get("Out").asNumber(), 1e-9);

        var s3 = eval("synchronizer", Map.of("In_1", WireValue.ZERO, "In_2", WireValue.ZERO), sync, 3);
        assertEquals(0.0, s3.get("Out").asNumber(), 1e-9);
        assertEquals(0.0, s3.get("ReadyCount").asNumber(), 1e-9);

        // 3. Signal Blocker: Zero vs HoldLast
        GateState blk = new GateState();
        var b1 = eval("signal_blocker", Map.of("In", WireValue.ofString("HELLO"), "Allow", WireValue.ONE, "HoldLast", WireValue.ONE), blk, 1);
        assertEquals("HELLO", b1.get("Out").asString());
        var b2 = eval("signal_blocker", Map.of("In", WireValue.ofString("NEW"), "Allow", WireValue.ZERO, "HoldLast", WireValue.ONE), blk, 2);
        assertEquals("HELLO", b2.get("Out").asString());
        var b3 = eval("signal_blocker", Map.of("In", WireValue.ofString("NEW"), "Allow", WireValue.ZERO, "HoldLast", WireValue.ZERO), blk, 3);
        assertEquals(0.0, b3.get("Out").asNumber(), 1e-9);
    }

    @Test
    void multiStatsControlMixerBitmaskAndQuatComposeWorkCleanly() {
        GateState st = new GateState();
        // Multi-Stats across 3 connected tanks
        var stats = eval("multi_stats", Map.of(
                "In_1", WireValue.ofNumber(40),
                "In_2", WireValue.ofNumber(10),
                "In_3", WireValue.ofNumber(70)
        ), st, 1);
        assertEquals(10.0, stats.get("MinVal").asNumber(), 1e-9);
        assertEquals(2.0, stats.get("MinIndex").asNumber(), 1e-9);
        assertEquals(70.0, stats.get("MaxVal").asNumber(), 1e-9);
        assertEquals(3.0, stats.get("MaxIndex").asNumber(), 1e-9);
        assertEquals(120.0, stats.get("Sum").asNumber(), 1e-9);
        assertEquals(40.0, stats.get("Avg").asNumber(), 1e-9);
        assertEquals(3.0, stats.get("Count").asNumber(), 1e-9);

        // Brass Control Mixer: Tank Drive (Preset 0) with peak normalization (Throttle=1, Yaw=0.5 -> [1.0, 0.333...])
        var mix = eval("control_mixer", Map.of(
                "Throttle", WireValue.ofNumber(1.0),
                "Yaw", WireValue.ofNumber(0.5),
                "Preset", WireValue.ofNumber(0),
                "Normalize", WireValue.ONE,
                "Gain", WireValue.ONE
        ), st, 2);
        assertEquals(1.0, mix.get("Out_1").asNumber(), 1e-6);
        assertEquals(1.0 / 3.0, mix.get("Out_2").asNumber(), 1e-6);

        // Bit Pack & Bit Unpack round-trip (9-bit Crafter mask 0b101001011 = 331)
        var unpacked = eval("bit_unpack", Map.of("Mask", WireValue.ofNumber(331)), st, 3);
        assertEquals(5.0, unpacked.get("SetCount").asNumber(), 1e-9);
        assertEquals(1.0, unpacked.get("Bit_0").asNumber(), 1e-9);
        assertEquals(1.0, unpacked.get("Bit_1").asNumber(), 1e-9);
        assertEquals(0.0, unpacked.get("Bit_2").asNumber(), 1e-9);
        assertEquals(1.0, unpacked.get("Bit_8").asNumber(), 1e-9);

        var packed = eval("bit_pack", Map.of(
                "Bit_0", WireValue.ONE, "Bit_1", WireValue.ONE,
                "Bit_3", WireValue.ONE, "Bit_6", WireValue.ONE, "Bit_8", WireValue.ONE
        ), st, 4);
        assertEquals(331.0, packed.get("Mask").asNumber(), 1e-9);
        assertEquals(5.0, packed.get("SetCount").asNumber(), 1e-9);

        // Quat Compose: A x invert(A) = Identity (0,0,0), plus 1-wire Angles (Vec3) on world_to_local
        var composed = eval("quat_compose", Map.of(
                "AnglesA", WireValue.ofVector(new Vec3d(25, 60, -30)),
                "AnglesB", WireValue.ofVector(new Vec3d(25, 60, -30)),
                "InvertB", WireValue.ONE
        ), st, 5);
        assertEquals(0.0, composed.get("Pitch").asNumber(), 1e-5);
        assertEquals(0.0, composed.get("Yaw").asNumber(), 1e-5);
        assertEquals(0.0, composed.get("Roll").asNumber(), 1e-5);

        // 1-wire Angles (Vec3) input on existing world_to_local (yaw +90 rotates +Z to +X, so world +X is local +Z)
        var w2l = eval("world_to_local", Map.of(
                "TargetPos", WireValue.ofVector(new Vec3d(10, 0, 0)),
                "OriginPos", WireValue.ofVector(Vec3d.ZERO),
                "Angles", WireValue.ofVector(new Vec3d(0, 90, 0))
        ), st, 6);
        assertEquals(10.0, w2l.get("Forward").asNumber(), 1e-5);
        assertEquals(0.0, w2l.get("Right").asNumber(), 1e-5);
    }
}
