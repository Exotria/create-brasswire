package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.EchoStabilizeStep;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.HarmonicEchoSample;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.HarnessTickResult;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.LeviathanStage;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.LeviathanStep;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Priority 5B Harmonic Echoes, 3-Phase Harmonic Leviathan puzzle, and
 * {@code Phase-Shift Harness} tether &amp; charge physics.
 */
class PhaseAndLeviathanTest {

    @Test
    void harmonicEchoFrequencyStaysInUltrasonicBandAndStabilizesOnMatch() {
        HarmonicEchoSample echo = PhaseAndLeviathanLogic.sampleNearbyEcho(42L, new Vec3d(100, 64, -50), 200L);
        assertTrue(echo.frequencyHz() >= PhaseAndLeviathanLogic.ECHO_FREQ_MIN_HZ
                && echo.frequencyHz() <= PhaseAndLeviathanLogic.ECHO_FREQ_MAX_HZ);
        assertTrue(echo.breadcrumbTier() >= 1 && echo.breadcrumbTier() <= 3);

        double prog = 0.0;
        boolean stabilized = false;
        for (int i = 0; i < 12; i++) {
            EchoStabilizeStep step = PhaseAndLeviathanLogic.stepEchoStabilization(0.9, prog, 0.25);
            assertTrue(step.matchingNow());
            prog = step.nextProgress();
            stabilized = step.stabilizedNow();
        }
        assertTrue(stabilized, "3.0s of matching speaker amplitude should stabilize Echo into Phase Shards");

        EchoStabilizeStep silent = PhaseAndLeviathanLogic.stepEchoStabilization(0.1, 0.5, 0.25);
        assertFalse(silent.matchingNow());
        assertTrue(silent.nextProgress() < 0.5);
    }

    @Test
    void harmonicLeviathanThreePhasePuzzleIsPausableAndCrystallizesPhaseCore() {
        Vec3d center = new Vec3d(0, 70, 0);
        LeviathanStage stage = LeviathanStage.DORMANT;
        double prog = 0.0;

        // Enter Phase 1
        LeviathanStep s = PhaseAndLeviathanLogic.stepLeviathan(stage, prog, true, 0, false, center, 10L, 0.25);
        assertEquals(LeviathanStage.CARRIER_LOCK, s.nextStage());
        stage = s.nextStage();
        prog = s.nextProgress();

        // Advance halfway then pause (carrierLocked=false) — progress must NOT reset!
        s = PhaseAndLeviathanLogic.stepLeviathan(stage, prog, true, 0, false, center, 20L, 2.0);
        double midProg = s.nextProgress();
        assertTrue(midProg >= 0.49);
        LeviathanStep paused = PhaseAndLeviathanLogic.stepLeviathan(stage, midProg, false, 0, false, center, 30L, 1.0);
        assertEquals(midProg, paused.nextProgress(), 1e-6, "Leviathan puzzle must remain pausable");

        // Finish Phase 1 -> Phase 2
        s = PhaseAndLeviathanLogic.stepLeviathan(stage, midProg, true, 0, false, center, 40L, 2.5);
        assertEquals(LeviathanStage.NODE_PINNING, s.nextStage());
        assertEquals(3, s.nodePositions().size());

        // Phase 2 requires 3 pinned nodes
        LeviathanStep partial = PhaseAndLeviathanLogic.stepLeviathan(s.nextStage(), 0.0, true, 2, false, center, 50L, 2.0);
        assertEquals(0.0, partial.nextProgress(), 1e-6);

        LeviathanStep pinned = PhaseAndLeviathanLogic.stepLeviathan(s.nextStage(), 0.0, true, 3, false, center, 60L, 4.1);
        assertEquals(LeviathanStage.HARMONIC_COLLAPSE, pinned.nextStage());

        // Phase 3 collapses on SonicPulse -> crystallizes Phase Core!
        LeviathanStep collapsed = PhaseAndLeviathanLogic.stepLeviathan(pinned.nextStage(), 1.0, true, 3, true, center, 70L, 0.25);
        assertTrue(collapsed.collapsedNow());
        assertEquals(LeviathanStage.CRYSTALLIZED, collapsed.nextStage());
    }

    @Test
    void phaseShiftHarnessEnforcesSolidDrainTetherLimitAndStormRecharge() {
        Vec3d anchor = new Vec3d(0, 64, 0);

        HarnessTickResult air = PhaseAndLeviathanLogic.stepPhaseHarness(1000, anchor, new Vec3d(5, 64, 0), false, 1.0);
        HarnessTickResult solid = PhaseAndLeviathanLogic.stepPhaseHarness(1000, anchor, new Vec3d(5, 64, 0), true, 1.0);
        assertTrue(air.stayPhased() && solid.stayPhased());
        assertTrue(solid.nextCharge() < air.nextCharge(), "Solid blocks must drain Phase-Shift Harness faster");

        // Tether > 32m snaps back safely
        HarnessTickResult tooFar = PhaseAndLeviathanLogic.stepPhaseHarness(800, anchor, new Vec3d(40, 64, 0), false, 0.25);
        assertFalse(tooFar.stayPhased());
        assertTrue(tooFar.snapBackToAnchor());

        // Recharge capped at MAX_CHARGE
        assertEquals(750, PhaseAndLeviathanLogic.rechargeHarness(500, PhaseAndLeviathanLogic.STORM_CHARGE_REFILL));
        assertEquals(PhaseAndLeviathanLogic.HARNESS_MAX_CHARGE, PhaseAndLeviathanLogic.rechargeHarness(950, 250));
    }
}
