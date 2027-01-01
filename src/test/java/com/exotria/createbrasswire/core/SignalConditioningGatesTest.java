package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for Priority 1 aviation & signal-conditioning gates:
 * remap (Clamp), deadzone_expo, hysteresis, conditional_rule, wave_generator,
 * drift_blocker, low_pass, fault_latch, and rate_eta.
 */
class SignalConditioningGatesTest {

    private record EvalResult(Map<String, WireValue> outputs, boolean requestedNextTick) {
        double num(String port) {
            return outputs.getOrDefault(port, WireValue.ZERO).asNumber();
        }

        boolean bool(String port) {
            return outputs.getOrDefault(port, WireValue.ZERO).asBoolean();
        }
    }

    private static EvalResult eval(
            String gateId,
            Map<String, WireValue> inputs,
            GateState state,
            long tick,
            Set<String> unloadedPorts
    ) {
        WireGateOp op = GateRegistry.get(gateId);
        Map<String, WireValue> out = new LinkedHashMap<>();
        AtomicBoolean nextTick = new AtomicBoolean(false);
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
                nextTick.set(true);
            }
        };
        op.evaluate(new GateEvalContext(wireCtx, state, out, 200, 1024));
        return new EvalResult(out, nextTick.get());
    }

    private static EvalResult eval(String gateId, Map<String, WireValue> inputs, GateState state, long tick) {
        return eval(gateId, inputs, state, tick, Set.of());
    }

    @Test
    void remapSupportsOptionalClamp() {
        Map<String, WireValue> base = Map.of(
                "Value", WireValue.ofNumber(2.0),
                "InMin", WireValue.ofNumber(0.0),
                "InMax", WireValue.ofNumber(1.0),
                "OutMin", WireValue.ofNumber(0.0),
                "OutMax", WireValue.ofNumber(10.0)
        );
        // Unclamped by default (backwards compatible)
        assertEquals(20.0, eval("remap", base, new GateState(), 1).num("Out"), 1e-9);

        // Clamped when Clamp = 1
        Map<String, WireValue> clampedHigh = new LinkedHashMap<>(base);
        clampedHigh.put("Clamp", WireValue.ofNumber(1.0));
        assertEquals(10.0, eval("remap", clampedHigh, new GateState(), 1).num("Out"), 1e-9);

        Map<String, WireValue> clampedLow = new LinkedHashMap<>(clampedHigh);
        clampedLow.put("Value", WireValue.ofNumber(-5.0));
        assertEquals(0.0, eval("remap", clampedLow, new GateState(), 1).num("Out"), 1e-9);
    }

    @Test
    void deadzoneExpoIsZeroInsideDeadzoneAndPreservesEndpoints() {
        GateState s = new GateState();
        // Inside deadzone -> 0
        assertEquals(0.0, eval("deadzone_expo", Map.of(
                "In", WireValue.ofNumber(0.08),
                "Deadzone", WireValue.ofNumber(0.1),
                "Expo", WireValue.ofNumber(2.0)
        ), s, 1).num("Out"), 1e-9);

        // Endpoints +/-1.0 remain +/-1.0 regardless of deadzone/expo
        assertEquals(1.0, eval("deadzone_expo", Map.of(
                "In", WireValue.ofNumber(1.0),
                "Deadzone", WireValue.ofNumber(0.1),
                "Expo", WireValue.ofNumber(2.5)
        ), s, 1).num("Out"), 1e-9);
        assertEquals(-1.0, eval("deadzone_expo", Map.of(
                "In", WireValue.ofNumber(-1.0),
                "Deadzone", WireValue.ofNumber(0.1),
                "Expo", WireValue.ofNumber(2.5)
        ), s, 1).num("Out"), 1e-9);

        // Midpoint (0.55 with dz=0.1 -> normalized 0.5, squared -> 0.25)
        assertEquals(0.25, eval("deadzone_expo", Map.of(
                "In", WireValue.ofNumber(0.55),
                "Deadzone", WireValue.ofNumber(0.1),
                "Expo", WireValue.ofNumber(2.0)
        ), s, 1).num("Out"), 1e-9);
        assertEquals(-0.25, eval("deadzone_expo", Map.of(
                "In", WireValue.ofNumber(-0.55),
                "Deadzone", WireValue.ofNumber(0.1),
                "Expo", WireValue.ofNumber(2.0)
        ), s, 1).num("Out"), 1e-9);
    }

    @Test
    void hysteresisHoldsStateInsideBandAndResetsCleanly() {
        GateState s = new GateState();
        assertFalse(eval("hysteresis", Map.of("Value", WireValue.ofNumber(0.5), "HighThreshold", WireValue.ofNumber(0.8), "LowThreshold", WireValue.ofNumber(0.2)), s, 1).bool("Out"));
        assertTrue(eval("hysteresis", Map.of("Value", WireValue.ofNumber(0.85), "HighThreshold", WireValue.ofNumber(0.8), "LowThreshold", WireValue.ofNumber(0.2)), s, 2).bool("Out"));
        // Inside band stays ON
        assertTrue(eval("hysteresis", Map.of("Value", WireValue.ofNumber(0.5), "HighThreshold", WireValue.ofNumber(0.8), "LowThreshold", WireValue.ofNumber(0.2)), s, 3).bool("Out"));
        // Drops below low -> OFF
        assertFalse(eval("hysteresis", Map.of("Value", WireValue.ofNumber(0.2), "HighThreshold", WireValue.ofNumber(0.8), "LowThreshold", WireValue.ofNumber(0.2)), s, 4).bool("Out"));
        // Inverted thresholds still work, and Reset clears ON state
        assertTrue(eval("hysteresis", Map.of("Value", WireValue.ofNumber(0.9), "HighThreshold", WireValue.ofNumber(0.2), "LowThreshold", WireValue.ofNumber(0.8)), s, 5).bool("Out"));
        assertFalse(eval("hysteresis", Map.of("Value", WireValue.ofNumber(0.9), "HighThreshold", WireValue.ofNumber(0.8), "LowThreshold", WireValue.ofNumber(0.2), "Reset", WireValue.ofNumber(1.0)), s, 6).bool("Out"));
    }

    @Test
    void conditionalRuleSupportsNumericHysteresisAndStringMatching() {
        GateState numState = new GateState();
        // IF In > 80 with Hysteresis = 5 -> ON at 81, stays ON at 76, OFF at 75
        assertFalse(eval("conditional_rule", Map.of("In", WireValue.ofNumber(80.0), "Op", WireValue.ofNumber(0), "Target", WireValue.ofNumber(80.0), "Hysteresis", WireValue.ofNumber(5.0)), numState, 1).bool("Out"));
        assertTrue(eval("conditional_rule", Map.of("In", WireValue.ofNumber(81.0), "Op", WireValue.ofNumber(0), "Target", WireValue.ofNumber(80.0), "Hysteresis", WireValue.ofNumber(5.0)), numState, 2).bool("Out"));
        assertTrue(eval("conditional_rule", Map.of("In", WireValue.ofNumber(76.0), "Op", WireValue.ofNumber(0), "Target", WireValue.ofNumber(80.0), "Hysteresis", WireValue.ofNumber(5.0)), numState, 3).bool("Out"));
        assertFalse(eval("conditional_rule", Map.of("In", WireValue.ofNumber(75.0), "Op", WireValue.ofNumber(0), "Target", WireValue.ofNumber(80.0), "Hysteresis", WireValue.ofNumber(5.0)), numState, 4).bool("Out"));

        // String == (Op=4) and != (Op=5)
        GateState strState = new GateState();
        assertTrue(eval("conditional_rule", Map.of(
                "In", WireValue.ofString("minecraft:plains"),
                "Op", WireValue.ofNumber(4),
                "Target", WireValue.ofString("minecraft:plains")
        ), strState, 1).bool("Out"));
        assertFalse(eval("conditional_rule", Map.of(
                "In", WireValue.ofString("minecraft:desert"),
                "Op", WireValue.ofNumber(4),
                "Target", WireValue.ofString("minecraft:plains")
        ), strState, 2).bool("Out"));
        assertTrue(eval("conditional_rule", Map.of(
                "In", WireValue.ofString("minecraft:desert"),
                "Op", WireValue.ofNumber(5),
                "Target", WireValue.ofString("minecraft:plains")
        ), strState, 3).bool("Out"));
    }

    @Test
    void waveGeneratorProducesSineSquareSawtoothPhaseInversionAndFreezesOnUnload() {
        // 1 Hz sine wave: 1 full cycle = 20 ticks; quarter-cycle = 5 ticks -> sin(90 deg) = +1.0
        GateState sine = new GateState();
        EvalResult r0 = eval("wave_generator", Map.of("Mode", WireValue.ofNumber(0), "Frequency", WireValue.ofNumber(1.0), "Amplitude", WireValue.ofNumber(2.0)), sine, 0);
        assertEquals(0.0, r0.num("Out"), 1e-9);
        assertTrue(r0.requestedNextTick());

        EvalResult r5 = eval("wave_generator", Map.of("Mode", WireValue.ofNumber(0), "Frequency", WireValue.ofNumber(1.0), "Amplitude", WireValue.ofNumber(2.0)), sine, 5);
        assertEquals(2.0, r5.num("Out"), 1e-9);
        assertEquals(90.0, r5.num("PhaseDeg"), 1e-9);

        // Active Noise Cancellation: 180-degree phase shift cancels the wave to 0!
        EvalResult r5Inv = eval("wave_generator", Map.of("Mode", WireValue.ofNumber(0), "Frequency", WireValue.ofNumber(1.0), "Amplitude", WireValue.ofNumber(2.0), "Phase", WireValue.ofNumber(180.0)), new GateState(), 0);
        GateState inv = new GateState();
        eval("wave_generator", Map.of("Mode", WireValue.ofNumber(0), "Frequency", WireValue.ofNumber(1.0), "Amplitude", WireValue.ofNumber(2.0), "Phase", WireValue.ofNumber(180.0)), inv, 0);
        EvalResult inv5 = eval("wave_generator", Map.of("Mode", WireValue.ofNumber(0), "Frequency", WireValue.ofNumber(1.0), "Amplitude", WireValue.ofNumber(2.0), "Phase", WireValue.ofNumber(180.0)), inv, 5);
        assertEquals(0.0, r5.num("Out") + inv5.num("Out"), 1e-9);
        assertEquals(180.0, r5Inv.num("PhaseDeg"), 1e-9);

        // Unloaded input freezes phase without jumping when chunk reloads later
        EvalResult frozen = eval("wave_generator", Map.of("Mode", WireValue.ofNumber(0), "Frequency", WireValue.ofNumber(1.0), "Amplitude", WireValue.ofNumber(2.0)), sine, 100, Set.of("Frequency"));
        assertEquals(2.0, frozen.num("Out"), 1e-9);
        assertFalse(frozen.requestedNextTick());
        // Reload at tick 100 -> still at 90 deg (no jump for elapsed 95 ticks!)
        EvalResult reloaded = eval("wave_generator", Map.of("Mode", WireValue.ofNumber(0), "Frequency", WireValue.ofNumber(1.0), "Amplitude", WireValue.ofNumber(2.0)), sine, 100);
        assertEquals(2.0, reloaded.num("Out"), 1e-9);

        // Square wave (Mode 1) and Sawtooth wave (Mode 2)
        GateState sq = new GateState();
        assertEquals(1.0, eval("wave_generator", Map.of("Mode", WireValue.ofNumber(1), "Frequency", WireValue.ofNumber(1.0)), sq, 0).num("Out"), 1e-9);
        assertEquals(-1.0, eval("wave_generator", Map.of("Mode", WireValue.ofNumber(1), "Frequency", WireValue.ofNumber(1.0)), sq, 10).num("Out"), 1e-9);

        GateState saw = new GateState();
        assertEquals(-1.0, eval("wave_generator", Map.of("Mode", WireValue.ofNumber(2), "Frequency", WireValue.ofNumber(1.0)), saw, 0).num("Out"), 1e-9);
        assertEquals(0.0, eval("wave_generator", Map.of("Mode", WireValue.ofNumber(2), "Frequency", WireValue.ofNumber(1.0)), saw, 10).num("Out"), 1e-9);
    }

    @Test
    void driftBlockerStripsDcOffsetPassesStepAndDecaysToSleep() {
        GateState s = new GateState();
        // First tick locks baseline to DC offset 100 -> Out = 0
        EvalResult t0 = eval("drift_blocker", Map.of("In", WireValue.ofNumber(100.0), "Alpha", WireValue.ofNumber(0.25)), s, 0);
        assertEquals(0.0, t0.num("Out"), 1e-9);
        assertEquals(100.0, t0.num("Baseline"), 1e-9);
        assertFalse(t0.requestedNextTick());

        // Sudden step +20 -> passes +15 on first tick (1 - 0.25)*20 and schedules decay
        EvalResult t1 = eval("drift_blocker", Map.of("In", WireValue.ofNumber(120.0), "Alpha", WireValue.ofNumber(0.25)), s, 1);
        assertEquals(15.0, t1.num("Out"), 1e-9);
        assertEquals(105.0, t1.num("Baseline"), 1e-9);
        assertTrue(t1.requestedNextTick());

        // Unloaded chunk freezes state cleanly
        EvalResult frozen = eval("drift_blocker", Map.of("In", WireValue.ofNumber(999.0), "Alpha", WireValue.ofNumber(0.25)), s, 2, Set.of("In"));
        assertEquals(15.0, frozen.num("Out"), 1e-9);
        assertEquals(105.0, frozen.num("Baseline"), 1e-9);

        // Decays exponentially to 0 and stops requesting ticks (0 CPU sleep)
        EvalResult last = t1;
        for (int tick = 3; tick < 80; tick++) {
            last = eval("drift_blocker", Map.of("In", WireValue.ofNumber(120.0), "Alpha", WireValue.ofNumber(0.25)), s, tick);
        }
        assertEquals(0.0, last.num("Out"), 1e-9);
        assertEquals(120.0, last.num("Baseline"), 1e-9);
        assertFalse(last.requestedNextTick());
    }

    @Test
    void lowPassFilterSmoothsStepAndSleepsAfterConvergence() {
        GateState s = new GateState();
        assertEquals(0.0, eval("low_pass", Map.of("In", WireValue.ofNumber(0.0), "Alpha", WireValue.ofNumber(0.5)), s, 0).num("Out"), 1e-9);
        EvalResult t1 = eval("low_pass", Map.of("In", WireValue.ofNumber(10.0), "Alpha", WireValue.ofNumber(0.5)), s, 1);
        assertEquals(5.0, t1.num("Out"), 1e-9);
        assertTrue(t1.requestedNextTick());
        EvalResult t2 = eval("low_pass", Map.of("In", WireValue.ofNumber(10.0), "Alpha", WireValue.ofNumber(0.5)), s, 2);
        assertEquals(7.5, t2.num("Out"), 1e-9);

        // Unloaded chunk holds last value
        assertEquals(7.5, eval("low_pass", Map.of("In", WireValue.ofNumber(100.0), "Alpha", WireValue.ofNumber(0.5)), s, 3, Set.of("In")).num("Out"), 1e-9);

        // Converges and sleeps
        EvalResult last = t2;
        for (int tick = 4; tick < 40; tick++) {
            last = eval("low_pass", Map.of("In", WireValue.ofNumber(10.0), "Alpha", WireValue.ofNumber(0.5)), s, tick);
        }
        assertEquals(10.0, last.num("Out"), 1e-9);
        assertFalse(last.requestedNextTick());
    }

    @Test
    void faultLatchSupportsSilenceAcknowledgeRecurrenceAndLatchedMode() {
        // 1. Live mode (Reset unwired): active faults self-clear, Acknowledge silences until new fault arrives
        GateState live = new GateState();
        EvalResult r1 = eval("fault_latch", Map.of("F0", WireValue.ofNumber(1), "Acknowledge", WireValue.ofNumber(0)), live, 1);
        assertEquals(1.0, r1.num("FaultMask"), 1e-9);
        assertTrue(r1.bool("AnyFault"));
        assertTrue(r1.bool("UnackedAlarm"));

        // Press Silence/Acknowledge -> UnackedAlarm stops, AnyFault remains steady amber!
        EvalResult r2 = eval("fault_latch", Map.of("F0", WireValue.ofNumber(1), "Acknowledge", WireValue.ofNumber(1)), live, 2);
        assertEquals(1.0, r2.num("FaultMask"), 1e-9);
        assertTrue(r2.bool("AnyFault"));
        assertFalse(r2.bool("UnackedAlarm"));

        // Even if Acknowledge stays stuck high, a NEW fault (F2 or MaskIn bit 9) MUST re-trigger UnackedAlarm!
        EvalResult r3 = eval("fault_latch", Map.of("F0", WireValue.ofNumber(1), "F2", WireValue.ofNumber(1), "Acknowledge", WireValue.ofNumber(1)), live, 3);
        assertEquals(5.0, r3.num("FaultMask"), 1e-9);
        assertTrue(r3.bool("UnackedAlarm"));

        // Faults clear -> mask drops to 0, and recurring F0 triggers fresh alarm
        eval("fault_latch", Map.of("F0", WireValue.ofNumber(0), "F2", WireValue.ofNumber(0), "Acknowledge", WireValue.ofNumber(0)), live, 4);
        EvalResult r5 = eval("fault_latch", Map.of("F0", WireValue.ofNumber(1), "Acknowledge", WireValue.ofNumber(0)), live, 5);
        assertTrue(r5.bool("UnackedAlarm"));

        // 2. Latched mode (Reset wired): momentary spike stays latched until Reset pulses
        GateState latched = new GateState();
        eval("fault_latch", Map.of("MaskIn", WireValue.ofNumber(1 << 10), "Reset", WireValue.ofNumber(0)), latched, 1);
        EvalResult held = eval("fault_latch", Map.of("MaskIn", WireValue.ofNumber(0), "Reset", WireValue.ofNumber(0)), latched, 2);
        assertEquals(1024.0, held.num("FaultMask"), 1e-9);
        assertTrue(held.bool("AnyFault"));
        EvalResult cleared = eval("fault_latch", Map.of("MaskIn", WireValue.ofNumber(0), "Reset", WireValue.ofNumber(1)), latched, 3);
        assertEquals(0.0, cleared.num("FaultMask"), 1e-9);
        assertFalse(cleared.bool("AnyFault"));
    }

    @Test
    void rateEtaComputesDrainFillEtaDutyCycleAndFreezesOnUnload() {
        GateState s = new GateState();
        // Start at 50 / 100 with Alpha=1.0 for exact instantaneous rate verification
        eval("rate_eta", Map.of("Value", WireValue.ofNumber(50.0), "Max", WireValue.ofNumber(100.0), "Alpha", WireValue.ofNumber(1.0)), s, 0);

        // Drain 10 units over 20 ticks (1 second) -> -10/sec, -600/min, TTE = 40 / 10 = 4.0s, TTF = 0, Duty = 1.0
        EvalResult drain = eval("rate_eta", Map.of("Value", WireValue.ofNumber(40.0), "Max", WireValue.ofNumber(100.0), "Alpha", WireValue.ofNumber(1.0)), s, 20);
        assertEquals(-10.0, drain.num("RatePerSec"), 1e-9);
        assertEquals(-600.0, drain.num("RatePerMin"), 1e-9);
        assertEquals(4.0, drain.num("TimeToEmpty"), 1e-9);
        assertEquals(0.0, drain.num("TimeToFull"), 1e-9);
        assertEquals(1.0, drain.num("DutyCycle"), 1e-9);

        // Fill +20 units over 20 ticks -> +20/sec, TTF = (100 - 60)/20 = 2.0s, TTE = 0
        EvalResult fill = eval("rate_eta", Map.of("Value", WireValue.ofNumber(60.0), "Max", WireValue.ofNumber(100.0), "Alpha", WireValue.ofNumber(1.0)), s, 40);
        assertEquals(20.0, fill.num("RatePerSec"), 1e-9);
        assertEquals(1200.0, fill.num("RatePerMin"), 1e-9);
        assertEquals(0.0, fill.num("TimeToEmpty"), 1e-9);
        assertEquals(2.0, fill.num("TimeToFull"), 1e-9);

        // Unloaded chunk freezes rate without reload dt spike
        EvalResult frozen = eval("rate_eta", Map.of("Value", WireValue.ofNumber(0.0), "Max", WireValue.ofNumber(100.0), "Alpha", WireValue.ofNumber(1.0)), s, 200, Set.of("Value"));
        assertEquals(20.0, frozen.num("RatePerSec"), 1e-9);
        assertEquals(2.0, frozen.num("TimeToFull"), 1e-9);

        // Stalled input decays to 0 and sleeps
        EvalResult stalled = eval("rate_eta", Map.of("Value", WireValue.ofNumber(60.0), "Max", WireValue.ofNumber(100.0), "Alpha", WireValue.ofNumber(1.0)), s, 220);
        assertEquals(0.0, stalled.num("RatePerSec"), 1e-9);
        assertEquals(0.0, stalled.num("DutyCycle"), 1e-9);
        assertFalse(stalled.requestedNextTick());
    }
}
