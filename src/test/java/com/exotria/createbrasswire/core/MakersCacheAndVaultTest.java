package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.resonance.MakersLockLogic;
import com.exotria.createbrasswire.core.resonance.MakersLockLogic.CacheFormula;
import com.exotria.createbrasswire.core.resonance.MakersLockLogic.LockStep;
import com.exotria.createbrasswire.core.resonance.MakersLockLogic.PinPair;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MakersCacheAndVaultTest {

    @Test
    void allFiveCacheFormulasEvaluateAccuratelyAndDriftingPinsChangeOverTime() {
        assertEquals(30.0, CacheFormula.SUM.evaluate(12.0, 18.0), 1e-4);
        assertEquals(15.0, CacheFormula.ABS_DIFF.evaluate(5.0, 20.0), 1e-4);
        assertEquals(100.0, CacheFormula.CLAMP_DOUBLE.evaluate(75.0, 0.0), 1e-4);
        assertEquals(0.0, CacheFormula.CLAMP_DOUBLE.evaluate(-10.0, 0.0), 1e-4);
        assertEquals(15.0, CacheFormula.AVERAGE.evaluate(10.0, 20.0), 1e-4);
        assertEquals(20.0, CacheFormula.MAX_AB.evaluate(10.0, 20.0), 1e-4);

        PinPair t0 = MakersLockLogic.sampleDriftingPins(42L, 0L);
        PinPair t50 = MakersLockLogic.sampleDriftingPins(42L, 50L);
        assertNotEquals(t0.a(), t50.a(), "Drifting lock pins must vary over time");
    }

    @Test
    void cacheLockRequiresSustainedFiveSecondMatchAndDecaysWhenWrong() {
        double prog = 0.0;
        for (int i = 0; i < 19; i++) {
            LockStep s = MakersLockLogic.stepCacheLock(CacheFormula.SUM, 10.0, 15.0, 25.0, prog, 0.25);
            assertTrue(s.matchedNow());
            assertFalse(s.unlockedNow());
            prog = s.nextProgress();
        }
        LockStep done = MakersLockLogic.stepCacheLock(CacheFormula.SUM, 10.0, 15.0, 25.0, prog, 0.25);
        assertTrue(done.unlockedNow());

        // Mismatched input decays lock progress
        LockStep wrong = MakersLockLogic.stepCacheLock(CacheFormula.SUM, 10.0, 15.0, 99.0, 0.6, 1.0);
        assertFalse(wrong.matchedNow());
        assertTrue(wrong.nextProgress() < 0.6);
    }

    @Test
    void harmonicVaultRequiresSustainedUltrasonicMatch() {
        double f0 = MakersLockLogic.sampleVaultTargetFreqHz(777L, 0L);
        assertTrue(f0 >= 22000.0 && f0 <= 46000.0);

        double prog = 0.0;
        for (int i = 0; i < 20; i++) {
            LockStep step = MakersLockLogic.stepVaultLock(0.8, prog, 0.25);
            prog = step.nextProgress();
            if (i == 19) {
                assertTrue(step.unlockedNow());
            }
        }
        LockStep weak = MakersLockLogic.stepVaultLock(0.1, 0.5, 1.0);
        assertFalse(weak.matchedNow());
        assertTrue(weak.nextProgress() < 0.5);
    }
}
