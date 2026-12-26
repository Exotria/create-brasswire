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
}
