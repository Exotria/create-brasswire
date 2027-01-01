package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.PidControllerMath;
import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClientSyncHygieneTest {

    @Test
    void nonPidGateStateIsStrippedCompletelyForClientSync() {
        GateState state = new GateState();
        for (int i = 0; i < 150; i++) {
            state.delayBuffer().addLast(WireValue.ofNumber(i));
        }
        LogBuffer log = LogBuffer.EMPTY.append(12L, LogBuffer.SEVERITY_WARN, "overtemp");
        state.putValue("held", WireValue.ofLogBuffer(log));
        state.putDouble("acc", 9.5);
        state.putLong("lastTick", 100L);

        assertFalse(state.isEmpty());
        assertEquals(150, state.delayBuffer().size());
        assertTrue(state.allValues().containsKey("held"));

        assertTrue(state.copyClientVisibleState("delay_ticks").isEmpty());
        assertTrue(state.copyClientVisibleState("hold_value").isEmpty());
        assertTrue(state.copyClientVisibleState("wave_generator").isEmpty());
    }

    @Test
    void pidClientVisibleStateKeepsNeedleAndAutoTuneFieldsWhileStrippingServerInternals() {
        GateState state = new GateState();
        state.putDouble(PidControllerMath.KEY_INTEGRAL, 14.2);
        state.putDouble(PidControllerMath.KEY_PREV_PROCESS, 88.0);
        state.putLong(PidControllerMath.KEY_LAST_TICK, 400L);
        state.putDouble(PidControllerMath.KEY_TUNE_BASE_OUT, 0.5);

        state.putDouble(PidControllerMath.KEY_NEEDLE, -0.375);
        state.putBoolean(PidControllerMath.KEY_SATURATED, true);
        state.putLong(PidControllerMath.KEY_TUNE_STATUS, PidControllerMath.TuneStatus.READY.ordinal());
        state.putDouble(PidControllerMath.KEY_TUNE_KP, 1.25);
        state.putDouble(PidControllerMath.KEY_TUNE_KI, 0.35);
        state.putDouble(PidControllerMath.KEY_TUNE_KD, 0.15);

        GateState clientState = state.copyClientVisibleState(PidControllerMath.GATE_ID);

        assertEquals(-0.375, PidControllerMath.getNeedle(clientState), 1e-9);
        assertTrue(PidControllerMath.isSaturated(clientState));
        assertEquals(PidControllerMath.TuneStatus.READY, PidControllerMath.getTuneStatus(clientState));
        assertEquals(1.25, PidControllerMath.getSuggestedKp(clientState), 1e-9);
        assertEquals(0.35, PidControllerMath.getSuggestedKi(clientState), 1e-9);
        assertEquals(0.15, PidControllerMath.getSuggestedKd(clientState), 1e-9);
        assertEquals(0.0, clientState.getDouble(PidControllerMath.KEY_INTEGRAL, 0.0), 1e-9);
        assertEquals(0.0, clientState.getDouble(PidControllerMath.KEY_PREV_PROCESS, 0.0), 1e-9);
        assertEquals(0L, clientState.getLong(PidControllerMath.KEY_LAST_TICK, 0L));
        assertEquals(0.0, clientState.getDouble(PidControllerMath.KEY_TUNE_BASE_OUT, 0.0), 1e-9);
        assertTrue(clientState.allValues().isEmpty());
        assertTrue(clientState.delayBuffer().isEmpty());
    }
}
