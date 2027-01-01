package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec.ControlStyle;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec.DragAxis;
import com.exotria.createbrasswire.core.analog.AnalogDragSessionMath;
import com.exotria.createbrasswire.core.analog.AnalogDragSessionMath.AudioTickKind;
import com.exotria.createbrasswire.core.analog.AnalogDragSessionMath.DragStepResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AnalogDragSessionTest {

    @Test
    void specSanitizesSwapsAndNormalizesNegativeZero() {
        AnalogControlSpec spec = new AnalogControlSpec(
                10.0, -10.0, -0.5, Double.NaN, true, null, null, "  Throttle   "
        );
        assertEquals(-10.0, spec.min());
        assertEquals(10.0, spec.max());
        assertEquals(0.0, spec.step());
        assertEquals(0.0, spec.defaultValue());
        assertEquals(ControlStyle.SLIDER, spec.style());
        assertEquals(DragAxis.VERTICAL, spec.dragAxis());
        assertEquals("Throttle", spec.label());

        AnalogControlSpec stepped = new AnalogControlSpec(
                -1.0, 1.0, 0.2, 0.0, true, ControlStyle.SLIDER, DragAxis.VERTICAL, "Trim"
        );
        double qZero = stepped.quantize(-0.0001);
        assertEquals(0.0, qZero);
        assertEquals(0, Double.compare(qZero, 0.0), "Negative zero must normalize to +0.0");
        assertEquals("0", stepped.formatValue(-0.0));
        assertEquals(0.6, stepped.quantize(0.61), 1e-9);
        assertEquals("0.6", stepped.formatValue(0.61));
        assertEquals(10, stepped.stepCount());
    }

    @Test
    void specHandlesDegenerateRangeAndRotaryPresets() {
        AnalogControlSpec flat = new AnalogControlSpec(
                5.0, 5.0, 1.0, 99.0, false, ControlStyle.LEVER, DragAxis.VERTICAL, "Fixed"
        );
        assertTrue(flat.isDegenerate());
        assertEquals(0.0, flat.toNormalized(5.0));
        assertEquals(5.0, flat.fromNormalized(0.75));
        assertEquals(5.0, flat.quantize(-42.0));
        assertEquals(0, flat.stepCount());
        assertEquals("5", flat.formatValue(5.0));

        AnalogControlSpec rotary = AnalogControlSpec.defaultRotary(6);
        assertEquals(0.0, rotary.min());
        assertEquals(5.0, rotary.max());
        assertEquals(1.0, rotary.step());
        assertEquals(5, rotary.stepCount());
        assertEquals(ControlStyle.ROTARY_SELECTOR, rotary.style());
        assertEquals(DragAxis.ANGULAR, rotary.dragAxis());

        AnalogControlSpec updated = rotary.withUserConfig(1.0, 4.0, 1.0, 2.0, false, "Mode");
        assertEquals(ControlStyle.ROTARY_SELECTOR, updated.style());
        assertEquals(DragAxis.ANGULAR, updated.dragAxis());
        assertEquals("Mode", updated.label());
        assertEquals(2.0, updated.defaultValue());
    }

    @Test
    void specFormatsCleanCompactValues() {
        AnalogControlSpec spec = new AnalogControlSpec(
                0.0, 100.0, 0.25, 0.0, false, ControlStyle.SLIDER, DragAxis.VERTICAL, ""
        );
        assertEquals("0", spec.formatValue(0.0));
        assertEquals("25", spec.formatValue(25.0));
        assertEquals("12.5", spec.formatValue(12.5));
        assertEquals("12.75", spec.formatValue(12.75));

        AnalogControlSpec continuous = AnalogControlSpec.defaultSlider();
        assertEquals("0.33", continuous.formatValue(1.0 / 3.0));
    }

    @Test
    void dragProjectionRespectsAxisAndShiftFineSensitivity() {
        // Vertical: pushing mouse up (negative dy) increases value
        AnalogControlSpec vertical = AnalogControlSpec.defaultSlider();
        AnalogDragSessionMath vSession = new AnalogDragSessionMath(vertical, 0.0, 200.0);
        DragStepResult vNormal = vSession.applyMouseDelta(50.0, -40.0, false);
        assertEquals(0.20, vNormal.value(), 1e-9);
        assertTrue(vNormal.valueChanged());

        DragStepResult vFine = vSession.applyMouseDelta(0.0, -40.0, true);
        assertEquals(0.24, vFine.value(), 1e-9); // 20% of 0.20 = 0.04

        // Horizontal: positive dx increases value
        AnalogControlSpec horizontal = new AnalogControlSpec(
                0.0, 10.0, 0.0, 0.0, false, ControlStyle.SLIDER, DragAxis.HORIZONTAL, ""
        );
        AnalogDragSessionMath hSession = new AnalogDragSessionMath(horizontal, 0.0, 200.0);
        DragStepResult hStep = hSession.applyMouseDelta(50.0, -100.0, false);
        assertEquals(2.5, hStep.value(), 1e-9);

        // Angular: dx - dy * 0.35
        AnalogControlSpec angular = new AnalogControlSpec(
                0.0, 10.0, 0.0, 0.0, false, ControlStyle.ROTARY_SELECTOR, DragAxis.ANGULAR, ""
        );
        AnalogDragSessionMath aSession = new AnalogDragSessionMath(angular, 0.0, 100.0);
        DragStepResult aStep = aSession.applyMouseDelta(10.0, -20.0, false);
        assertEquals(1.7, aStep.value(), 1e-9); // (10 + 7) / 100 * 10 = 1.7
    }

    @Test
    void softCenterDetentCapturesHoldsAndBreaksOutSmoothly() {
        AnalogControlSpec spec = new AnalogControlSpec(
                -10.0, 10.0, 0.0, 0.0, true, ControlStyle.LEVER, DragAxis.VERTICAL, "Pitch"
        );
        AnalogDragSessionMath session = new AnalogDragSessionMath(spec, -1.0, 100.0);
        // -1.0 is norm 0.45. Moving up by 3.0px (+0.03 norm) enters [0.475, 0.525] detent band.
        DragStepResult captured = session.applyMouseDelta(0.0, -3.0, false);
        assertTrue(captured.inCenterDetent());
        assertEquals(0.0, captured.value(), 1e-9);
        assertEquals(AudioTickKind.DETENT_SNAP, captured.audioTick());
        assertEquals(1.15f, captured.audioPitch(), 1e-5f);

        // Small wiggle (+4.0px = +0.04 norm < 0.055 breakout) stays locked at center
        DragStepResult held = session.applyMouseDelta(0.0, -4.0, false);
        assertTrue(held.inCenterDetent());
        assertEquals(0.0, held.value(), 1e-9);
        assertFalse(held.valueChanged());
        assertEquals(AudioTickKind.NONE, held.audioTick());

        // Another +3.0px reaches accumulator 0.07 -> overflow = 0.015 past breakout -> norm 0.515 -> value 0.3
        DragStepResult exited = session.applyMouseDelta(0.0, -3.0, false);
        assertFalse(exited.inCenterDetent());
        assertEquals(0.3, exited.value(), 1e-9);
    }

    @Test
    void fineModeBreaksOutOfDetentWithSmallerDeadZone() {
        AnalogControlSpec spec = new AnalogControlSpec(
                -1.0, 1.0, 0.0, 0.0, true, ControlStyle.SLIDER, DragAxis.VERTICAL, ""
        );
        AnalogDragSessionMath session = new AnalogDragSessionMath(spec, 0.0, 100.0);
        assertTrue(session.isInCenterDetent());

        // Fine breakout is 0.055 * 0.40 = 0.022 norm. At 0.20 sensitivity, 15px = +0.03 norm.
        DragStepResult exited = session.applyMouseDelta(0.0, -15.0, true);
        assertFalse(exited.inCenterDetent());
        assertEquals(0.016, exited.value(), 1e-6); // overflow = 0.008 -> 0.508 -> 0.016
    }

    @Test
    void audioTicksProgressAndLimitThudDoesNotSpam() {
        AnalogControlSpec spec = new AnalogControlSpec(
                0.0, 4.0, 1.0, 0.0, false, ControlStyle.ROTARY_SELECTOR, DragAxis.HORIZONTAL, ""
        );
        AnalogDragSessionMath session = new AnalogDragSessionMath(spec, 0.0, 100.0);

        DragStepResult s1 = session.applyMouseDelta(25.0, 0.0, false); // 0 -> 1
        assertEquals(1.0, s1.value(), 1e-9);
        assertEquals(AudioTickKind.STEP_TICK, s1.audioTick());
        float p1 = s1.audioPitch();

        DragStepResult s2 = session.applyMouseDelta(25.0, 0.0, false); // 1 -> 2
        assertEquals(AudioTickKind.STEP_TICK, s2.audioTick());
        assertTrue(s2.audioPitch() > p1, "Step tick pitch should climb with value");

        DragStepResult top = session.applyMouseDelta(100.0, 0.0, false); // hits max = 4
        assertEquals(4.0, top.value(), 1e-9);
        assertEquals(AudioTickKind.LIMIT_THUD, top.audioTick());
        assertEquals(0.78f, top.audioPitch(), 1e-5f);

        DragStepResult pinned = session.applyMouseDelta(50.0, 0.0, false); // still at max
        assertEquals(4.0, pinned.value(), 1e-9);
        assertFalse(pinned.valueChanged());
        assertEquals(AudioTickKind.NONE, pinned.audioTick());

        DragStepResult bottom = session.applyMouseDelta(-200.0, 0.0, false); // hits min = 0
        assertEquals(0.0, bottom.value(), 1e-9);
        assertEquals(AudioTickKind.LIMIT_THUD, bottom.audioTick());
        assertEquals(0.65f, bottom.audioPitch(), 1e-5f);
    }

    @Test
    void networkThrottlingAndResetToDefaultWorkAsSpecified() {
        AnalogControlSpec spec = new AnalogControlSpec(
                0.0, 10.0, 0.0, 3.0, false, ControlStyle.SLIDER, DragAxis.VERTICAL, ""
        );
        AnalogDragSessionMath session = new AnalogDragSessionMath(spec, 3.0, 100.0);

        // No change yet
        assertFalse(session.shouldSendNetworkUpdate(100L, false));
        // Force final always sends
        assertTrue(session.shouldSendNetworkUpdate(100L, true));

        session.applyMouseDelta(0.0, -20.0, false); // 3 -> 5
        assertTrue(session.shouldSendNetworkUpdate(100L, false));
        session.markNetworkSent(100L);

        // Same value: skip
        assertFalse(session.shouldSendNetworkUpdate(200L, false));

        // Changed before 50ms interval: throttled
        session.applyMouseDelta(0.0, -20.0, false); // 5 -> 7
        assertFalse(session.shouldSendNetworkUpdate(149L, false));
        // At 50ms interval: send
        assertTrue(session.shouldSendNetworkUpdate(150L, false));
        // Release bypasses interval throttle
        assertTrue(session.shouldSendNetworkUpdate(110L, true));

        DragStepResult reset = session.resetToDefault();
        assertEquals(3.0, reset.value(), 1e-9);
        assertTrue(reset.valueChanged());
        assertEquals(AudioTickKind.STEP_TICK, reset.audioTick());
        assertEquals(3.0, session.currentValue(), 1e-9);

        DragStepResult repeatReset = session.resetToDefault();
        assertFalse(repeatReset.valueChanged());
        assertEquals(AudioTickKind.NONE, repeatReset.audioTick());
    }
}
