package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.analog.AnalogScaleMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.TransitionRateLimiter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AnalogScalerTest {

    @Test
    void raw0To15ExactRoundTrip() {
        AnalogScaler scaler = AnalogScaler.DEFAULT_RAW_EXACT;
        for (int s = 0; s <= 15; s++) {
            double wireVal = scaler.toWireNumber(s);
            assertEquals(s, wireVal, 1e-9);
            assertEquals(s, scaler.toRedstoneStrength(wireVal, -1));
        }
        assertEquals(0, scaler.toRedstoneStrength(-5.0, -1));
        assertEquals(15, scaler.toRedstoneStrength(99.0, -1));
    }

    @Test
    void normalized0To1RoundTrip() {
        AnalogScaler scaler = new AnalogScaler(AnalogScaleMode.NORMALIZED_0_1, 0.0, 1.0, 0.0);
        for (int s = 0; s <= 15; s++) {
            double norm = scaler.toWireNumber(s);
            assertEquals(s / 15.0, norm, 1e-9);
            assertEquals(s, scaler.toRedstoneStrength(norm, -1));
        }
    }

    @Test
    void customRangeAndDegenerateSafety() {
        AnalogScaler scaler = new AnalogScaler(AnalogScaleMode.CUSTOM_RANGE, -100.0, 100.0, 0.0);
        assertEquals(-100.0, scaler.toWireNumber(0), 1e-9);
        assertEquals(100.0, scaler.toWireNumber(15), 1e-9);
        assertEquals(0, scaler.toRedstoneStrength(-100.0, -1));
        assertEquals(15, scaler.toRedstoneStrength(100.0, -1));
        assertEquals(8, scaler.toRedstoneStrength(0.0, -1)); // midpoint 7.5 rounds to 8

        AnalogScaler degenerate = new AnalogScaler(AnalogScaleMode.CUSTOM_RANGE, 50.0, 50.0, 0.0);
        assertEquals(50.0, degenerate.toWireNumber(7), 1e-9);
        assertEquals(15, degenerate.toRedstoneStrength(50.0, -1));
        assertEquals(0, degenerate.toRedstoneStrength(49.0, -1));
    }

    @Test
    void hysteresisDeadbandPreventsBoundaryChatter() {
        AnalogScaler scaler = new AnalogScaler(AnalogScaleMode.RAW_0_15, 0.0, 15.0, 0.25);
        // Currently emitted level = 7; threshold to step is 0.5 + 0.25 = 0.75 (i.e. >= 7.75 or <= 6.25)
        assertEquals(7, scaler.toRedstoneStrength(7.49, 7));
        assertEquals(7, scaler.toRedstoneStrength(7.51, 7));
        assertEquals(7, scaler.toRedstoneStrength(7.70, 7));
        assertEquals(8, scaler.toRedstoneStrength(7.76, 7));

        // Now at 8, dropping slightly below 7.5 stays at 8 until <= 7.25
        assertEquals(8, scaler.toRedstoneStrength(7.49, 8));
        assertEquals(8, scaler.toRedstoneStrength(7.30, 8));
        assertEquals(7, scaler.toRedstoneStrength(7.24, 8));
    }

    @Test
    void transitionRateLimiterEnforcesCooldownAndDiagnosticFlag() {
        TransitionRateLimiter limiter = new TransitionRateLimiter();
        assertTrue(limiter.canTransition(100, 2));
        limiter.recordTransition(100);
        assertFalse(limiter.isRateLimited(100));

        assertFalse(limiter.canTransition(101, 2));
        assertTrue(limiter.isRateLimited(101));

        assertTrue(limiter.canTransition(102, 2));
        limiter.recordTransition(102);

        // Diagnostic badge clears after 20 quiet ticks
        assertFalse(limiter.isRateLimited(125));
    }
}
