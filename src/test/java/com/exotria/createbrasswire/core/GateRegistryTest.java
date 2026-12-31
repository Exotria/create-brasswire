package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateCategory;
import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GateRegistryTest {

    private static Map<String, WireValue> eval(
            String gateId,
            Map<String, WireValue> inputs,
            GateState state,
            long tick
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
                return inputs.getOrDefault(inputPortId, WireValue.ZERO);
            }

            @Override
            public boolean isConnected(String inputPortId) {
                return inputs.containsKey(inputPortId);
            }

            @Override
            public boolean isSourceUnloaded(String inputPortId) {
                return false;
            }

            @Override
            public void requestNextTick() {}
        };
        op.evaluate(new GateEvalContext(wireCtx, state, out, 200, 1024));
        return out;
    }

    @Test
    void allSixCategoriesRegistered() {
        for (GateCategory cat : GateCategory.values()) {
            assertFalse(GateRegistry.byCategory(cat).isEmpty(), "Expected gates in category " + cat);
        }
        assertTrue(GateRegistry.all().size() >= 60);
    }

    @Test
    void arithmeticGatesAndEdgeCases() {
        GateState st = new GateState();
        assertEquals(10.0, eval("add", Map.of("A", WireValue.ofNumber(3), "B", WireValue.ofNumber(7)), st, 1).get("Out").asNumber(), 1e-9);
        assertEquals(0.0, eval("divide", Map.of("A", WireValue.ofNumber(5), "B", WireValue.ZERO), st, 1).get("Out").asNumber(), 1e-9);
        assertEquals(0.0, eval("sqrt", Map.of("A", WireValue.ofNumber(-9)), st, 1).get("Out").asNumber(), 1e-9);
        assertEquals(15.0, eval("clamp", Map.of("Value", WireValue.ofNumber(25), "Min", WireValue.ZERO, "Max", WireValue.ofNumber(15)), st, 1).get("Out").asNumber(), 1e-9);

        // Degenerate remap InMin == InMax returns OutMin safely
        assertEquals(5.0, eval("remap", Map.of(
                "Value", WireValue.ofNumber(10),
                "InMin", WireValue.ofNumber(10),
                "InMax", WireValue.ofNumber(10),
                "OutMin", WireValue.ofNumber(5),
                "OutMax", WireValue.ofNumber(15)
        ), st, 1).get("Out").asNumber(), 1e-9);

        assertEquals(1.0, eval("sin", Map.of("Angle", WireValue.ofNumber(90)), st, 1).get("Out").asNumber(), 1e-9);
        assertEquals(45.0, eval("atan2", Map.of("Y", WireValue.ofNumber(1), "X", WireValue.ofNumber(1)), st, 1).get("Out").asNumber(), 1e-9);
    }

    @Test
    void comparisonAndLogicGates() {
        GateState st = new GateState();
        assertTrue(eval("equal", Map.of("A", WireValue.ofNumber(1.0000001), "B", WireValue.ofNumber(1.0), "Epsilon", WireValue.ofNumber(1e-5)), st, 1).get("Out").asBoolean());
        assertTrue(eval("in_range", Map.of("Value", WireValue.ofNumber(7), "Min", WireValue.ofNumber(0), "Max", WireValue.ofNumber(15)), st, 1).get("Out").asBoolean());
        assertTrue(eval("xor", Map.of("A", WireValue.ONE, "B", WireValue.ZERO), st, 1).get("Out").asBoolean());
        assertEquals("hello", eval("mux2", Map.of("Sel", WireValue.ONE, "A", WireValue.ofString("no"), "B", WireValue.ofString("hello")), st, 1).get("Out").asString());
    }

    @Test
    void memoryAndStatefulGates() {
        // SR latch is reset-dominant on tie
        GateState sr = new GateState();
        assertTrue(eval("sr_latch", Map.of("Set", WireValue.ONE, "Reset", WireValue.ZERO), sr, 1).get("Out").asBoolean());
        assertTrue(eval("sr_latch", Map.of("Set", WireValue.ZERO, "Reset", WireValue.ZERO), sr, 2).get("Out").asBoolean());
        assertFalse(eval("sr_latch", Map.of("Set", WireValue.ONE, "Reset", WireValue.ONE), sr, 3).get("Out").asBoolean());

        // Counter increments on rising edge only
        GateState cnt = new GateState();
        assertEquals(2.0, eval("counter", Map.of("Inc", WireValue.ONE, "Step", WireValue.ofNumber(2)), cnt, 1).get("Out").asNumber(), 1e-9);
        assertEquals(2.0, eval("counter", Map.of("Inc", WireValue.ONE, "Step", WireValue.ofNumber(2)), cnt, 2).get("Out").asNumber(), 1e-9);
        eval("counter", Map.of("Inc", WireValue.ZERO, "Step", WireValue.ofNumber(2)), cnt, 3);
        assertEquals(4.0, eval("counter", Map.of("Inc", WireValue.ONE, "Step", WireValue.ofNumber(2)), cnt, 4).get("Out").asNumber(), 1e-9);

        // Delay line shifts values cleanly
        GateState dly = new GateState();
        assertEquals(0.0, eval("delay_ticks", Map.of("In", WireValue.ofNumber(9), "Ticks", WireValue.ofNumber(2)), dly, 1).get("Out").asNumber(), 1e-9);
        assertEquals(0.0, eval("delay_ticks", Map.of("In", WireValue.ofNumber(0), "Ticks", WireValue.ofNumber(2)), dly, 2).get("Out").asNumber(), 1e-9);
        assertEquals(9.0, eval("delay_ticks", Map.of("In", WireValue.ofNumber(0), "Ticks", WireValue.ofNumber(2)), dly, 3).get("Out").asNumber(), 1e-9);
    }

    @Test
    void pidControllerClampsAndAvoidsWindup() {
        GateState pid = new GateState();
        double lastIntegral = 0.0;
        for (int t = 1; t <= 40; t++) {
            Map<String, WireValue> out = eval("pid_controller", Map.of(
                    "Setpoint", WireValue.ofNumber(100.0),
                    "Process", WireValue.ofNumber(0.0),
                    "Kp", WireValue.ofNumber(1.0),
                    "Ki", WireValue.ofNumber(1.0),
                    "Kd", WireValue.ofNumber(0.0),
                    "OutMin", WireValue.ofNumber(-15.0),
                    "OutMax", WireValue.ofNumber(15.0)
            ), pid, t);
            assertEquals(15.0, out.get("Out").asNumber(), 1e-9);
            lastIntegral = out.get("Integral").asNumber();
        }
        // Because output saturated high with positive error on every tick, integral must not wind up
        assertEquals(0.0, lastIntegral, 1e-9);
    }

    @Test
    void stringGatesParseCreateDisplayStrings() {
        GateState st = new GateState();
        Map<String, WireValue> rpm = eval("parse_number", Map.of("In", WireValue.ofString("128 RPM"), "Index", WireValue.ZERO), st, 1);
        assertEquals(128.0, rpm.get("Out").asNumber(), 1e-9);
        assertTrue(rpm.get("Valid").asBoolean());

        Map<String, WireValue> pct = eval("parse_number", Map.of("In", WireValue.ofString("Fill: 64.5%"), "Index", WireValue.ZERO), st, 1);
        assertEquals(64.5, pct.get("Out").asNumber(), 1e-9);

        Map<String, WireValue> neg = eval("parse_number", Map.of("In", WireValue.ofString("Delta -12 mB/t"), "Index", WireValue.ZERO), st, 1);
        assertEquals(-12.0, neg.get("Out").asNumber(), 1e-9);

        Map<String, WireValue> formatted = eval("format", Map.of(
                "Template", WireValue.ofString("Speed: {0} RPM"),
                "A", WireValue.ofNumber(64.0)
        ), st, 1);
        assertEquals("Speed: 64 RPM", formatted.get("Out").asString());
    }

    @Test
    void vectorGatesAndAngles() {
        GateState st = new GateState();
        WireValue composed = eval("vec_compose", Map.of(
                "X", WireValue.ofNumber(3),
                "Y", WireValue.ofNumber(4),
                "Z", WireValue.ZERO
        ), st, 1).get("Out");
        assertEquals(5.0, eval("vec_length", Map.of("In", composed), st, 1).get("Out").asNumber(), 1e-9);

        WireValue cross = eval("vec_cross", Map.of(
                "A", WireValue.ofVector(1, 0, 0),
                "B", WireValue.ofVector(0, 1, 0)
        ), st, 1).get("Out");
        assertEquals(new Vec3d(0, 0, 1), cross.asVector());

        Map<String, WireValue> angles = eval("vec_to_angles", Map.of("In", WireValue.ofVector(0, 0, 1)), st, 1);
        assertEquals(0.0, angles.get("Pitch").asNumber(), 1e-6);
        assertEquals(0.0, angles.get("Yaw").asNumber(), 1e-6);
    }

    @Test
    void statefulGatesFreezeWithoutWindupOrDriftWhenInputUnloaded() {
        java.util.concurrent.atomic.AtomicBoolean nextTickRequested = new java.util.concurrent.atomic.AtomicBoolean();

        // 1. PID Controller: runs ticks 1-2, then Process input unloads on ticks 3-10, then reloads on tick 11
        GateState pid = new GateState();
        Map<String, WireValue> pidInputs = Map.of(
                "Setpoint", WireValue.ofNumber(10.0),
                "Process", WireValue.ofNumber(0.0),
                "Kp", WireValue.ofNumber(1.0),
                "Ki", WireValue.ofNumber(2.0),
                "Kd", WireValue.ofNumber(0.0),
                "OutMin", WireValue.ofNumber(-100.0),
                "OutMax", WireValue.ofNumber(100.0)
        );
        Map<String, WireValue> pidLoaded = evalAtTick("pid_controller", pidInputs, java.util.Set.of(), pid, 1L, nextTickRequested);
        pidLoaded = evalAtTick("pid_controller", pidInputs, java.util.Set.of(), pid, 2L, nextTickRequested);
        assertTrue(pidLoaded.get("LinkValid").asBoolean());
        double frozenOut = pidLoaded.get("Out").asNumber();
        double frozenIntegral = pidLoaded.get("Integral").asNumber();
        assertTrue(frozenIntegral > 0.0);

        nextTickRequested.set(false);
        Map<String, WireValue> pidUnloaded = evalAtTick("pid_controller", pidInputs, java.util.Set.of("Process"), pid, 10L, nextTickRequested);
        assertEquals(frozenOut, pidUnloaded.get("Out").asNumber(), 1e-9, "PID output must freeze while input unloaded");
        assertEquals(frozenIntegral, pidUnloaded.get("Integral").asNumber(), 1e-9, "PID integral must not wind up while input unloaded");
        assertFalse(pidUnloaded.get("LinkValid").asBoolean(), "PID LinkValid must drop to 0 while input unloaded");
        assertFalse(nextTickRequested.get(), "Frozen PID must not request next tick");

        // Reload on tick 11: dt must be 1 tick (0.05s), NOT 9 ticks!
        Map<String, WireValue> pidResumed = evalAtTick("pid_controller", pidInputs, java.util.Set.of(), pid, 11L, nextTickRequested);
        assertTrue(pidResumed.get("LinkValid").asBoolean());
        assertEquals(frozenIntegral + 10.0 * (1.0 / 20.0), pidResumed.get("Integral").asNumber(), 1e-9);

        // 2. Smoother: ramps halfway, then Target unloads
        GateState sm = new GateState();
        evalAtTick("smoother", Map.of("Target", WireValue.ofNumber(0.0), "Rate", WireValue.ofNumber(20.0)), java.util.Set.of(), sm, 1L, nextTickRequested);
        Map<String, WireValue> smStep = evalAtTick("smoother", Map.of("Target", WireValue.ofNumber(10.0), "Rate", WireValue.ofNumber(20.0)), java.util.Set.of(), sm, 2L, nextTickRequested);
        double smBeforeUnload = smStep.get("Out").asNumber();
        assertEquals(1.0, smBeforeUnload, 1e-9);

        nextTickRequested.set(false);
        Map<String, WireValue> smFrozen = evalAtTick("smoother", Map.of("Target", WireValue.ofNumber(10.0), "Rate", WireValue.ofNumber(20.0)), java.util.Set.of("Target"), sm, 3L, nextTickRequested);
        assertEquals(smBeforeUnload, smFrozen.get("Out").asNumber(), 1e-9, "Smoother must freeze when Target is unloaded");
        assertFalse(nextTickRequested.get(), "Frozen Smoother must not request next tick");

        // 3. Timer / Oscillator: freezes elapsed time when Run input is unloaded
        GateState timer = new GateState();
        Map<String, WireValue> timerInputs = Map.of("Run", WireValue.ONE, "IntervalTicks", WireValue.ofNumber(10.0), "Duty", WireValue.ofNumber(0.5));
        evalAtTick("timer_oscillator", timerInputs, java.util.Set.of(), timer, 1L, nextTickRequested);
        long elapsedBefore = timer.getLong("elapsed", -1L);

        nextTickRequested.set(false);
        Map<String, WireValue> timerFrozen = evalAtTick("timer_oscillator", timerInputs, java.util.Set.of("Run"), timer, 25L, nextTickRequested);
        assertEquals(elapsedBefore, timer.getLong("elapsed", -1L), "Timer elapsed must freeze while input unloaded");
        assertTrue(timerFrozen.get("Out").asBoolean(), "Timer must hold its last output while frozen");
        assertFalse(nextTickRequested.get(), "Frozen Timer must not request next tick");
    }

    private static Map<String, WireValue> evalAtTick(
            String gateId,
            Map<String, WireValue> inputs,
            java.util.Set<String> unloadedPorts,
            GateState state,
            long tick,
            java.util.concurrent.atomic.AtomicBoolean nextTickFlag
    ) {
        WireGateOp op = GateRegistry.get(gateId);
        Map<String, WireValue> out = new LinkedHashMap<>();
        WireEvaluationContext wireCtx = new WireEvaluationContext() {
            @Override public long currentTick() { return tick; }
            @Override public WireValue getInput(String inputPortId) { return inputs.getOrDefault(inputPortId, WireValue.ZERO); }
            @Override public boolean isConnected(String inputPortId) { return inputs.containsKey(inputPortId); }
            @Override public boolean isSourceUnloaded(String inputPortId) { return unloadedPorts.contains(inputPortId); }
            @Override public boolean hasAnyUnloadedInput() { return !unloadedPorts.isEmpty(); }
            @Override public void requestNextTick() { nextTickFlag.set(true); }
        };
        op.evaluate(new GateEvalContext(wireCtx, state, out, 200, 1024));
        return out;
    }
}
