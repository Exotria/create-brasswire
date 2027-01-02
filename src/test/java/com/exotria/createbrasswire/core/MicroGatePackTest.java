package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.FormulaEvaluator;
import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCategory;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for the State, Timing &amp; Axis Micro-Gate Pack:
 * {@code selector}, {@code randomizer}, {@code ramp_timer}, {@code axis_combiner},
 * upgraded {@code counter}, and {@code FormulaEvaluator} {@code rand()}.
 */
class MicroGatePackTest {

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
    void formulaRandHandlesZeroTwoArgsSwappedBoundsAndCaching() {
        Set<Double> samples = new HashSet<>();
        for (int i = 0; i < 32; i++) {
            FormulaEvaluator.EvalResult r = FormulaEvaluator.evaluate("rand()", WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO);
            assertTrue(r.valid());
            double v = r.value().asNumber();
            assertTrue(v >= 0.0 && v < 1.0, "rand() out of [0, 1): " + v);
            samples.add(v);
        }
        assertTrue(samples.size() > 1, "Cached rand() AST must produce fresh random samples");

        for (int i = 0; i < 32; i++) {
            FormulaEvaluator.EvalResult r = FormulaEvaluator.evaluate("rand(10, -5)", WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO);
            assertTrue(r.valid());
            double v = r.value().asNumber();
            assertTrue(v >= -5.0 && v < 10.0, "rand(10, -5) out of [-5, 10): " + v);
        }

        FormulaEvaluator.EvalResult degenerate = FormulaEvaluator.evaluate("rand(7.5, 7.5)", WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO);
        assertTrue(degenerate.valid());
        assertEquals(7.5, degenerate.value().asNumber(), 1e-9);

        assertFalse(FormulaEvaluator.evaluate("rand(5)", WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO).valid());
        assertFalse(FormulaEvaluator.evaluate("rand(1, 2, 3)", WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO).valid());
    }

    @Test
    void allFourNewGatesAreTierOneTimingControl() {
        for (String id : new String[]{"selector", "randomizer", "ramp_timer", "axis_combiner"}) {
            assertTrue(GateRegistry.contains(id), "Missing gate: " + id);
            assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate(id), "Expected Tier 1 for: " + id);
            assertEquals(ChipCategory.TIMING_CONTROL, ChipCatalog.getOrDefault("gate:" + id).category());
        }
    }

    @Test
    void selectorMaintainsExclusiveOneHotStateAcrossSetNextPrevReset() {
        GateState st = new GateState();
        AtomicBoolean tickReq = new AtomicBoolean();

        Map<String, WireValue> out = evalWithDefaults("selector", Map.of("StateCount", WireValue.ofNumber(6)), Set.of(), st, 1, tickReq);
        assertOneHot(out, 0);
        assertFalse(tickReq.get());

        // Jump straight to Set_5 (index 4)
        out = eval("selector", Map.of("StateCount", WireValue.ofNumber(6), "Set_5", WireValue.ONE), st, 2);
        assertOneHot(out, 4);

        // Next wraps 4 -> 5 -> 0
        out = eval("selector", Map.of("StateCount", WireValue.ofNumber(6), "Next", WireValue.ONE), st, 3);
        assertOneHot(out, 5);
        eval("selector", Map.of("StateCount", WireValue.ofNumber(6), "Next", WireValue.ZERO), st, 4);
        out = eval("selector", Map.of("StateCount", WireValue.ofNumber(6), "Next", WireValue.ONE), st, 5);
        assertOneHot(out, 0);

        // Prev wraps 0 -> 5
        out = eval("selector", Map.of("StateCount", WireValue.ofNumber(6), "Prev", WireValue.ONE), st, 6);
        assertOneHot(out, 5);

        // Shrinking StateCount clamps active index safely into [0, StateCount-1]
        out = eval("selector", Map.of("StateCount", WireValue.ofNumber(3)), st, 7);
        assertOneHot(out, 2);

        // Reset overrides back to channel 0
        out = eval("selector", Map.of("StateCount", WireValue.ofNumber(3), "Reset", WireValue.ONE), st, 8);
        assertOneHot(out, 0);
    }

    private static void assertOneHot(Map<String, WireValue> out, int expectedIndex) {
        assertEquals(expectedIndex, (int) Math.round(out.get("ActiveIndex").asNumber()));
        for (int i = 0; i < 8; i++) {
            boolean bit = out.get("Out_" + (i + 1)).asBoolean();
            assertEquals(i == expectedIndex, bit, "Unexpected state on Out_" + (i + 1));
        }
    }

    @Test
    void randomizerShuffleBagIsNoRepeatSeededAndSupportsNumericSampling() {
        GateState stA = new GateState();
        GateState stB = new GateState();

        // Before first trigger: ActiveIndex = -1, all outputs off
        Map<String, WireValue> init = eval("randomizer", Map.of("Count", WireValue.ofNumber(4), "Seed", WireValue.ofNumber(42)), stA, 1);
        assertEquals(-1.0, init.get("ActiveIndex").asNumber(), 1e-9);
        assertEquals(4.0, init.get("BagRemaining").asNumber(), 1e-9);
        for (int i = 1; i <= 8; i++) {
            assertFalse(init.get("Out_" + i).asBoolean());
        }

        // First 4 triggers must hit all 4 channels exactly once (no repeats) and match across identical seeds
        Set<Integer> seen = new HashSet<>();
        long tick = 2;
        for (int draw = 0; draw < 4; draw++) {
            Map<String, WireValue> trigIn = Map.of(
                    "Trigger", WireValue.ONE,
                    "Count", WireValue.ofNumber(4),
                    "Min", WireValue.ofNumber(10),
                    "Max", WireValue.ofNumber(20),
                    "Integer", WireValue.ONE,
                    "Seed", WireValue.ofNumber(42)
            );
            Map<String, WireValue> a = eval("randomizer", trigIn, stA, tick);
            Map<String, WireValue> b = eval("randomizer", trigIn, stB, tick);
            int idxA = (int) Math.round(a.get("ActiveIndex").asNumber());
            int idxB = (int) Math.round(b.get("ActiveIndex").asNumber());
            assertEquals(idxA, idxB, "Seeded shuffle-bag sequence must be deterministic");
            assertEquals(a.get("Value").asNumber(), b.get("Value").asNumber(), 1e-9);
            assertTrue(seen.add(idxA), "Shuffle bag must not repeat before exhausting all channels");
            assertEquals(3 - draw, (int) Math.round(a.get("BagRemaining").asNumber()));
            double val = a.get("Value").asNumber();
            assertTrue(val >= 10.0 && val <= 20.0 && val == Math.rint(val), "Expected integer in [10, 20]: " + val);
            assertOneHot(a, idxA);
            tick++;
            // Drop trigger
            Map<String, WireValue> offIn = Map.of("Trigger", WireValue.ZERO, "Count", WireValue.ofNumber(4), "Seed", WireValue.ofNumber(42));
            eval("randomizer", offIn, stA, tick);
            eval("randomizer", offIn, stB, tick);
            tick++;
        }
        assertEquals(Set.of(0, 1, 2, 3), seen);

        // 5th trigger refills the bag cleanly (BagRemaining returns to 3)
        Map<String, WireValue> refill = eval("randomizer", Map.of(
                "Trigger", WireValue.ONE,
                "Count", WireValue.ofNumber(4),
                "Seed", WireValue.ofNumber(42)
        ), stA, tick);
        assertEquals(3.0, refill.get("BagRemaining").asNumber(), 1e-9);

        // Reset clears active index and bag
        Map<String, WireValue> reset = eval("randomizer", Map.of(
                "Reset", WireValue.ONE,
                "Count", WireValue.ofNumber(4),
                "Seed", WireValue.ofNumber(42)
        ), stA, tick + 1);
        assertEquals(-1.0, reset.get("ActiveIndex").asNumber(), 1e-9);
        assertEquals(4.0, reset.get("BagRemaining").asNumber(), 1e-9);
    }

    @Test
    void rampTimerModesChargeDrainOneShotAutoLoopAndUnloadFreeze() {
        AtomicBoolean req = new AtomicBoolean();

        // Mode 0: Count Up / Hold
        GateState hold = new GateState();
        Map<String, WireValue> out = evalWithDefaults("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ZERO), Set.of(), hold, 1, req);
        assertEquals(0.0, out.get("Progress").asNumber(), 1e-9);
        assertTrue(out.get("Running").asBoolean());

        out = evalWithDefaults("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ZERO), Set.of(), hold, 3, req);
        assertEquals(0.5, out.get("Progress").asNumber(), 1e-9);
        assertEquals(0.1, out.get("ElapsedSec").asNumber(), 1e-9);

        // Pause holds progress and stops requesting ticks
        req.set(false);
        out = evalWithDefaults("ramp_timer", Map.of("Run", WireValue.ZERO, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ZERO), Set.of(), hold, 10, req);
        assertEquals(0.5, out.get("Progress").asNumber(), 1e-9);
        assertFalse(out.get("Running").asBoolean());
        assertFalse(req.get());

        // Freeze on unloaded input without jump
        req.set(false);
        out = evalWithDefaults("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ZERO), Set.of("Run"), hold, 50, req);
        assertEquals(0.5, out.get("Progress").asNumber(), 1e-9);
        assertFalse(out.get("Running").asBoolean());
        assertFalse(req.get());

        // Complete from 0.5 -> 1.0 emitting 1-tick Finished pulse
        out = evalWithDefaults("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ZERO), Set.of(), hold, 51, req);
        assertEquals(0.5, out.get("Progress").asNumber(), 1e-9);
        out = evalWithDefaults("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ZERO), Set.of(), hold, 53, req);
        assertEquals(1.0, out.get("Progress").asNumber(), 1e-9);
        assertTrue(out.get("Finished").asBoolean());
        assertFalse(out.get("Running").asBoolean());

        req.set(false);
        out = evalWithDefaults("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ZERO), Set.of(), hold, 54, req);
        assertFalse(out.get("Finished").asBoolean());
        assertFalse(req.get());

        // Mode 1: Charge & Drain
        GateState cd = new GateState();
        eval("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ONE, "DrainRate", WireValue.ofNumber(2)), cd, 1);
        out = eval("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ONE, "DrainRate", WireValue.ofNumber(2)), cd, 3);
        assertEquals(0.5, out.get("Progress").asNumber(), 1e-9);
        // Drain at 2x speed: 1 tick drains 0.5 -> back to 0.0
        out = eval("ramp_timer", Map.of("Run", WireValue.ZERO, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ONE, "DrainRate", WireValue.ofNumber(2)), cd, 4);
        assertEquals(0.0, out.get("Progress").asNumber(), 1e-9);
        assertFalse(out.get("Running").asBoolean());

        // Mode 2: One-Shot runs autonomously after Run drops
        GateState os = new GateState();
        eval("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ofNumber(2)), os, 1);
        out = eval("ramp_timer", Map.of("Run", WireValue.ZERO, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ofNumber(2)), os, 3);
        assertEquals(0.5, out.get("Progress").asNumber(), 1e-9);
        assertTrue(out.get("Running").asBoolean());
        out = eval("ramp_timer", Map.of("Run", WireValue.ZERO, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ofNumber(2)), os, 5);
        assertEquals(1.0, out.get("Progress").asNumber(), 1e-9);
        assertTrue(out.get("Finished").asBoolean());

        // Mode 3: Auto-Loop wraps modulo 1.0 and pulses Finished
        GateState lp = new GateState();
        eval("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ofNumber(3)), lp, 1);
        out = eval("ramp_timer", Map.of("Run", WireValue.ONE, "DurationTicks", WireValue.ofNumber(4), "Mode", WireValue.ofNumber(3)), lp, 6);
        assertEquals(0.25, out.get("Progress").asNumber(), 1e-9);
        assertTrue(out.get("Finished").asBoolean());
        assertTrue(out.get("Running").asBoolean());
    }

    @Test
    void axisCombinerCancelsScalesAndSlews() {
        GateState instant = new GateState();
        assertEquals(5.0, eval("axis_combiner", Map.of("Positive", WireValue.ofNumber(15), "Negative", WireValue.ZERO, "Scale", WireValue.ofNumber(5)), instant, 1).get("Out").asNumber(), 1e-9);
        assertEquals(-5.0, eval("axis_combiner", Map.of("Positive", WireValue.ZERO, "Negative", WireValue.ONE, "Scale", WireValue.ofNumber(5)), instant, 2).get("Out").asNumber(), 1e-9);
        assertEquals(0.0, eval("axis_combiner", Map.of("Positive", WireValue.ofNumber(15), "Negative", WireValue.ofNumber(15), "Scale", WireValue.ofNumber(5)), instant, 3).get("Out").asNumber(), 1e-9);

        // Slew mode: RampPerSec = 20 -> 1.0 unit/tick
        GateState slew = new GateState();
        AtomicBoolean req = new AtomicBoolean();
        assertEquals(0.0, evalWithDefaults("axis_combiner", Map.of("Positive", WireValue.ZERO, "Negative", WireValue.ZERO, "Scale", WireValue.ofNumber(4), "RampPerSec", WireValue.ofNumber(20)), Set.of(), slew, 1, req).get("Out").asNumber(), 1e-9);
        req.set(false);
        assertEquals(1.0, evalWithDefaults("axis_combiner", Map.of("Positive", WireValue.ONE, "Negative", WireValue.ZERO, "Scale", WireValue.ofNumber(4), "RampPerSec", WireValue.ofNumber(20)), Set.of(), slew, 2, req).get("Out").asNumber(), 1e-9);
        assertTrue(req.get());
        req.set(false);
        assertEquals(4.0, evalWithDefaults("axis_combiner", Map.of("Positive", WireValue.ONE, "Negative", WireValue.ZERO, "Scale", WireValue.ofNumber(4), "RampPerSec", WireValue.ofNumber(20)), Set.of(), slew, 5, req).get("Out").asNumber(), 1e-9);
        assertFalse(req.get());
    }

    @Test
    void counterTargetAndAutoWrapAreStrictSupersetOfLegacyCounter() {
        // Legacy unbounded mode (Target = 0)
        GateState legacy = new GateState();
        Map<String, WireValue> legOut = eval("counter", Map.of("Dec", WireValue.ONE), legacy, 1);
        assertEquals(-1.0, legOut.get("Out").asNumber(), 1e-9);
        assertEquals(0.0, legOut.get("Progress").asNumber(), 1e-9);
        assertFalse(legOut.get("Reached").asBoolean());

        // Capped non-wrapping mode (Target = 2, Wrap = 0)
        GateState cap = new GateState();
        Map<String, WireValue> out = eval("counter", Map.of("Inc", WireValue.ONE, "Target", WireValue.ofNumber(2)), cap, 1);
        assertEquals(1.0, out.get("Out").asNumber(), 1e-9);
        assertEquals(0.5, out.get("Progress").asNumber(), 1e-9);
        assertFalse(out.get("Reached").asBoolean());
        eval("counter", Map.of("Inc", WireValue.ZERO, "Target", WireValue.ofNumber(2)), cap, 2);
        out = eval("counter", Map.of("Inc", WireValue.ONE, "Target", WireValue.ofNumber(2)), cap, 3);
        assertEquals(2.0, out.get("Out").asNumber(), 1e-9);
        assertEquals(1.0, out.get("Progress").asNumber(), 1e-9);
        assertTrue(out.get("Reached").asBoolean());
        eval("counter", Map.of("Inc", WireValue.ZERO, "Target", WireValue.ofNumber(2)), cap, 4);
        out = eval("counter", Map.of("Inc", WireValue.ONE, "Target", WireValue.ofNumber(2)), cap, 5);
        assertEquals(2.0, out.get("Out").asNumber(), 1e-9);
        assertTrue(out.get("Reached").asBoolean());

        // Auto-wrap mode (Target = 2, Wrap = 1)
        GateState wrap = new GateState();
        AtomicBoolean req = new AtomicBoolean();
        out = evalWithDefaults("counter", Map.of("Inc", WireValue.ONE, "Target", WireValue.ofNumber(2), "Wrap", WireValue.ONE), Set.of(), wrap, 1, req);
        assertEquals(1.0, out.get("Out").asNumber(), 1e-9);
        assertFalse(out.get("Reached").asBoolean());
        eval("counter", Map.of("Inc", WireValue.ZERO, "Target", WireValue.ofNumber(2), "Wrap", WireValue.ONE), wrap, 2);

        req.set(false);
        out = evalWithDefaults("counter", Map.of("Inc", WireValue.ONE, "Target", WireValue.ofNumber(2), "Wrap", WireValue.ONE), Set.of(), wrap, 3, req);
        assertEquals(0.0, out.get("Out").asNumber(), 1e-9);
        assertEquals(0.0, out.get("Progress").asNumber(), 1e-9);
        assertTrue(out.get("Reached").asBoolean());
        assertTrue(req.get(), "Wrapped counter must schedule next tick to clear Reached pulse");

        out = eval("counter", Map.of("Inc", WireValue.ONE, "Target", WireValue.ofNumber(2), "Wrap", WireValue.ONE), wrap, 4);
        assertFalse(out.get("Reached").asBoolean());

        // Dec wraps below 0 to Target - Step
        out = eval("counter", Map.of("Dec", WireValue.ONE, "Target", WireValue.ofNumber(2), "Wrap", WireValue.ONE), wrap, 5);
        assertEquals(1.0, out.get("Out").asNumber(), 1e-9);
    }
}
