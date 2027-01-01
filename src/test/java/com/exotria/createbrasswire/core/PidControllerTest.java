package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.PidControllerMath;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for the PID Controller Superset ({@link PidControllerMath}):
 * deadband, explicit windup clamp, single-wire Debug output, responsiveness presets,
 * normalized error needle, open-loop step-test Auto-Tune, and safe world-load reset.
 */
class PidControllerTest {

    private static Map<String, WireValue> eval(
            Map<String, WireValue> inputs,
            Set<String> unloadedPorts,
            GateState state,
            long tick,
            AtomicBoolean nextTickOut
    ) {
        WireGateOp op = GateRegistry.get(PidControllerMath.GATE_ID);
        Map<String, WireValue> out = new LinkedHashMap<>();
        WireEvaluationContext wireCtx = new WireEvaluationContext() {
            @Override
            public long currentTick() { return tick; }

            @Override
            public WireValue getInput(String portId) {
                if (inputs.containsKey(portId)) return inputs.get(portId);
                for (PortSpec p : op.ports()) {
                    if (p.direction() == PortDirection.INPUT && p.id().equals(portId)) {
                        return p.defaultValue();
                    }
                }
                return WireValue.ZERO;
            }

            @Override
            public boolean isConnected(String portId) { return inputs.containsKey(portId); }

            @Override
            public boolean isSourceUnloaded(String portId) { return unloadedPorts.contains(portId); }

            @Override
            public boolean hasAnyUnloadedInput() { return !unloadedPorts.isEmpty(); }

            @Override
            public void requestNextTick() {
                if (nextTickOut != null) nextTickOut.set(true);
            }
        };
        op.evaluate(new GateEvalContext(wireCtx, state, out, 200, 1024));
        return out;
    }

    @Test
    void deadbandSuppressesMicroJitterWithoutWindup() {
        GateState s = new GateState();
        AtomicBoolean nextTick = new AtomicBoolean();
        Map<String, WireValue> out = eval(Map.of(
                "Setpoint", WireValue.ofNumber(100.0),
                "Process", WireValue.ofNumber(99.6),
                "Kp", WireValue.ofNumber(2.0),
                "Ki", WireValue.ofNumber(1.0),
                "Deadband", WireValue.ofNumber(0.5)
        ), Set.of(), s, 1L, nextTick);

        assertEquals(0.0, out.get("Out").asNumber(), 1e-9, "Output must stay 0 inside deadband");
        assertEquals(0.0, out.get("Integral").asNumber(), 1e-9, "Integral must not accumulate inside deadband");
        assertEquals(0.4, out.get("Error").asNumber(), 1e-9, "Raw Error output still reports true delta");
        assertEquals(0.0, PidControllerMath.getNeedle(s), 1e-9, "Needle centers cleanly inside deadband");
        assertFalse(nextTick.get(), "PID inside deadband should sleep with zero idle ticks");
    }

    @Test
    void explicitIntegralMaxClampsWindup() {
        GateState s = new GateState();
        double integral = 0.0;
        for (int t = 1; t <= 80; t++) {
            Map<String, WireValue> out = eval(Map.of(
                    "Setpoint", WireValue.ofNumber(10.0),
                    "Process", WireValue.ofNumber(0.0),
                    "Kp", WireValue.ofNumber(0.1),
                    "Ki", WireValue.ofNumber(1.0),
                    "OutMin", WireValue.ofNumber(-100.0),
                    "OutMax", WireValue.ofNumber(100.0),
                    "IntegralMax", WireValue.ofNumber(2.5)
            ), Set.of(), s, t, null);
            integral = out.get("Integral").asNumber();
        }
        assertEquals(2.5, integral, 1e-9, "Explicit IntegralMax must clamp accumulated integral");
    }

    @Test
    void debugPortEmitsSetpointProcessAndOutputVec3() {
        GateState s = new GateState();
        Map<String, WireValue> out = eval(Map.of(
                "Setpoint", WireValue.ofNumber(64.0),
                "Process", WireValue.ofNumber(50.0),
                "Kp", WireValue.ofNumber(0.5),
                "OutMin", WireValue.ofNumber(-20.0),
                "OutMax", WireValue.ofNumber(20.0)
        ), Set.of(), s, 1L, null);

        Vec3d debug = out.get("Debug").asVector();
        assertEquals(64.0, debug.x(), 1e-9, "Debug.x must carry Setpoint");
        assertEquals(50.0, debug.y(), 1e-9, "Debug.y must carry Process");
        assertEquals(7.0, debug.z(), 1e-9, "Debug.z must carry Output");
    }

    @Test
    void responsivenessPresetsMatchAndCycle() {
        for (PidControllerMath.Responsiveness preset : PidControllerMath.Responsiveness.values()) {
            assertEquals(preset, PidControllerMath.Responsiveness.match(preset.kp(), preset.ki(), preset.kd()));
            assertNotNull(preset.next());
        }
        assertNull(PidControllerMath.Responsiveness.match(3.14, 0.27, 0.01));
    }

    @Test
    void errorNeedleCentersScalesAndPegsWhenSaturated() {
        GateState s = new GateState();

        // Locked on target -> needle centered
        eval(Map.of(
                "Setpoint", WireValue.ofNumber(10.0),
                "Process", WireValue.ofNumber(10.0),
                "Kp", WireValue.ofNumber(1.0),
                "OutMin", WireValue.ofNumber(-10.0),
                "OutMax", WireValue.ofNumber(10.0)
        ), Set.of(), s, 1L, null);
        assertEquals(0.0, PidControllerMath.getNeedle(s), 1e-9);
        assertFalse(PidControllerMath.isSaturated(s));

        // Moderate positive error -> partial right deflection
        eval(Map.of(
                "Setpoint", WireValue.ofNumber(15.0),
                "Process", WireValue.ofNumber(10.0),
                "Kp", WireValue.ofNumber(1.0),
                "OutMin", WireValue.ofNumber(-10.0),
                "OutMax", WireValue.ofNumber(10.0)
        ), Set.of(), s, 2L, null);
        assertEquals(0.5, PidControllerMath.getNeedle(s), 1e-9);
        assertFalse(PidControllerMath.isSaturated(s));

        // Large negative error -> saturated low -> pegged left at -1.0
        eval(Map.of(
                "Setpoint", WireValue.ofNumber(-50.0),
                "Process", WireValue.ofNumber(10.0),
                "Kp", WireValue.ofNumber(1.0),
                "OutMin", WireValue.ofNumber(-10.0),
                "OutMax", WireValue.ofNumber(10.0)
        ), Set.of(), s, 3L, null);
        assertEquals(-1.0, PidControllerMath.getNeedle(s), 1e-9);
        assertTrue(PidControllerMath.isSaturated(s));
    }

    @Test
    void stepTestAutoTuneMeasuresPlantAndSuggestsConvergentGains() {
        GateState s = new GateState();
        // Simulated first-order plant: dy/dt = (2.0 * u - y) / 0.5  (K = 2.0, tau = 0.5s)
        double y = 0.0;
        double dt = 1.0 / 20.0;

        // Arm via GUI request helper
        PidControllerMath.requestAutoTune(s);
        boolean sawNudge = false;
        long tick = 1L;
        for (; tick <= 60; tick++) {
            Map<String, WireValue> out = eval(Map.of(
                    "Setpoint", WireValue.ofNumber(10.0),
                    "Process", WireValue.ofNumber(y),
                    "OutMin", WireValue.ofNumber(-15.0),
                    "OutMax", WireValue.ofNumber(15.0)
            ), Set.of(), s, tick, null);

            double u = out.get("Out").asNumber();
            if (Math.abs(u) > 1.0) {
                sawNudge = true;
            }
            // Advance simulated plant
            y += ((2.0 * u - y) / 0.5) * dt;

            if (PidControllerMath.getTuneStatus(s) == PidControllerMath.TuneStatus.READY) {
                break;
            }
        }

        assertTrue(sawNudge, "Step-test must briefly nudge output");
        assertEquals(PidControllerMath.TuneStatus.READY, PidControllerMath.getTuneStatus(s),
                "Step-test should complete with READY status on responsive plant");

        double sugKp = PidControllerMath.getSuggestedKp(s);
        double sugKi = PidControllerMath.getSuggestedKi(s);
        double sugKd = PidControllerMath.getSuggestedKd(s);
        assertTrue(sugKp > 0.05 && sugKp < 10.0, "Suggested Kp should be sane: " + sugKp);
        assertTrue(sugKi > 0.05 && sugKi < 10.0, "Suggested Ki should be sane: " + sugKi);
        assertTrue(sugKd >= 0.0 && sugKd < 5.0, "Suggested Kd should be sane: " + sugKd);

        // Verify the suggested gains actually stabilize the plant near Setpoint = 10.0!
        y = 0.0;
        GateState freshPid = new GateState();
        for (long t = 1; t <= 160; t++) {
            Map<String, WireValue> out = eval(Map.of(
                    "Setpoint", WireValue.ofNumber(10.0),
                    "Process", WireValue.ofNumber(y),
                    "Kp", WireValue.ofNumber(sugKp),
                    "Ki", WireValue.ofNumber(sugKi),
                    "Kd", WireValue.ofNumber(sugKd),
                    "OutMin", WireValue.ofNumber(-15.0),
                    "OutMax", WireValue.ofNumber(15.0)
            ), Set.of(), freshPid, t, null);
            double u = out.get("Out").asNumber();
            y += ((2.0 * u - y) / 0.5) * dt;
        }
        assertEquals(10.0, y, 0.35, "Auto-tuned PID gains should smoothly converge simulated plant to Setpoint");
    }

    @Test
    void stepTestReportsNoResponseWhenPlantDoesNotMove() {
        GateState s = new GateState();
        // Trigger via AutoTune wire port rising edge
        for (long t = 1; t <= 50; t++) {
            eval(Map.of(
                    "Setpoint", WireValue.ofNumber(10.0),
                    "Process", WireValue.ofNumber(0.0), // Unwired / frozen sensor
                    "AutoTune", WireValue.ONE,
                    "OutMin", WireValue.ofNumber(-15.0),
                    "OutMax", WireValue.ofNumber(15.0)
            ), Set.of(), s, t, null);
            if (PidControllerMath.getTuneStatus(s) == PidControllerMath.TuneStatus.NO_RESPONSE) {
                break;
            }
        }
        assertEquals(PidControllerMath.TuneStatus.NO_RESPONSE, PidControllerMath.getTuneStatus(s));
    }

    @Test
    void stepTestAbortsCleanlyOnUnloadOrReset() {
        GateState s = new GateState();
        PidControllerMath.requestAutoTune(s);
        eval(Map.of("Setpoint", WireValue.ofNumber(10.0), "Process", WireValue.ZERO), Set.of(), s, 1L, null);
        assertEquals(PidControllerMath.TuneStatus.TESTING, PidControllerMath.getTuneStatus(s));

        // Unloaded input cancels active step-test immediately
        eval(Map.of("Setpoint", WireValue.ofNumber(10.0), "Process", WireValue.ZERO), Set.of("Process"), s, 2L, null);
        assertEquals(PidControllerMath.TuneStatus.IDLE, PidControllerMath.getTuneStatus(s));

        // Reset cancels active step-test immediately
        PidControllerMath.requestAutoTune(s);
        eval(Map.of("Setpoint", WireValue.ofNumber(10.0), "Process", WireValue.ZERO), Set.of(), s, 3L, null);
        assertEquals(PidControllerMath.TuneStatus.TESTING, PidControllerMath.getTuneStatus(s));
        eval(Map.of("Setpoint", WireValue.ofNumber(10.0), "Process", WireValue.ZERO, "Reset", WireValue.ONE), Set.of(), s, 4L, null);
        assertEquals(PidControllerMath.TuneStatus.IDLE, PidControllerMath.getTuneStatus(s));
    }

    @Test
    void worldLoadResetClearsIntegralButPreservesCompletedTuneSuggestions() {
        GateState s = new GateState();
        s.putDouble(PidControllerMath.KEY_INTEGRAL, 42.0);
        s.putDouble(PidControllerMath.KEY_LAST_OUT, 12.0);
        s.putDouble(PidControllerMath.KEY_NEEDLE, 0.8);
        s.putBoolean(PidControllerMath.KEY_SATURATED, true);
        s.putLong(PidControllerMath.KEY_TUNE_STATUS, PidControllerMath.TuneStatus.READY.code());
        s.putDouble(PidControllerMath.KEY_TUNE_KP, 1.25);
        s.putDouble(PidControllerMath.KEY_TUNE_KI, 0.45);
        s.putDouble(PidControllerMath.KEY_TUNE_KD, 0.08);

        PidControllerMath.resetVolatileRuntimeState(s);

        assertEquals(0.0, s.getDouble(PidControllerMath.KEY_INTEGRAL, -1.0), 1e-9);
        assertEquals(0.0, PidControllerMath.getNeedle(s), 1e-9);
        assertFalse(PidControllerMath.isSaturated(s));
        // Completed suggestion remains intact for the player to inspect/apply
        assertEquals(PidControllerMath.TuneStatus.READY, PidControllerMath.getTuneStatus(s));
        assertEquals(1.25, PidControllerMath.getSuggestedKp(s), 1e-9);
        assertEquals(0.45, PidControllerMath.getSuggestedKi(s), 1e-9);
        assertEquals(0.08, PidControllerMath.getSuggestedKd(s), 1e-9);
    }
}
