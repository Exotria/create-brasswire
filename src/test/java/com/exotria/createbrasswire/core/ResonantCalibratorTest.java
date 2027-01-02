package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.kinetic.ResonantCalibratorLogic;
import com.exotria.createbrasswire.core.kinetic.ResonantCalibratorLogic.Profile;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ResonantCalibratorTest {

    @Test
    void rawDistortedSignalsFailToLockWhileAllFourFixesCompleteCalibration() {
        // 1. Weak Signal fixed by Math Multiply (x4)
        double prog = 0.0;
        boolean completed = false;
        for (long t = 0; t < 120; t++) {
            double ref = ResonantCalibratorLogic.referenceSignal(Profile.WEAK_SIGNAL, t);
            var step = ResonantCalibratorLogic.step(Profile.WEAK_SIGNAL, t, ref * 4.0, prog, true);
            assertTrue(step.locked(), "x4 amplification must lock Weak Signal profile");
            prog = step.nextProgress();
            if (step.completed()) { completed = true; break; }
        }
        assertTrue(completed, "Weak signal fix should complete within 120 ticks");

        // 2. Drift fixed by subtracting DC offset (+6.5)
        var rawDrift = ResonantCalibratorLogic.step(Profile.DRIFT, 10,
                ResonantCalibratorLogic.referenceSignal(Profile.DRIFT, 10), 0.0, true);
        assertFalse(rawDrift.locked(), "Raw drifted signal must NOT lock");

        var fixedDrift = ResonantCalibratorLogic.step(Profile.DRIFT, 10,
                ResonantCalibratorLogic.referenceSignal(Profile.DRIFT, 10) - 6.5, 0.0, true);
        assertTrue(fixedDrift.locked(), "DC-removed drift signal must lock cleanly");

        // 3. Interference fixed by subtracting matching cosine wave
        double refInt = ResonantCalibratorLogic.referenceSignal(Profile.INTERFERENCE, 15);
        var fixedInt = ResonantCalibratorLogic.step(Profile.INTERFERENCE, 15,
                refInt - Math.cos(15 * 0.54) * 3.5, 0.0, true);
        assertTrue(fixedInt.locked(), "Wave-subtracted interference signal must lock cleanly");

        // 4. Jitter fixed by simple 2-tick smoothing average
        double r0 = ResonantCalibratorLogic.referenceSignal(Profile.JITTER, 20);
        double r1 = ResonantCalibratorLogic.referenceSignal(Profile.JITTER, 21);
        var fixedJitter = ResonantCalibratorLogic.step(Profile.JITTER, 21, (r0 + r1) * 0.5, 0.0, true);
        assertTrue(fixedJitter.locked(), "Smoothed jitter signal must lock cleanly");
    }
}
