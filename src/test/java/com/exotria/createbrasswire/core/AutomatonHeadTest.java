package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.AgencyDecision;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.BountyPins;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.BountyStep;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.BsideDecodeStep;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.CompanionMode;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.DiscBsideArchive;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.SelfTestBounty;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.SharedConsciousnessRegistry;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.SharedHeadMind;
import com.exotria.createbrasswire.core.phonograph.PhonographLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Priority 5B {@code Salvaged Automaton Head} & {@code Replica Automaton Head}:
 * shared {@code HeadID} consciousness, progressive Self-Test Bounties, Vanilla Music Disc
 * hidden B-side groove decoding, diegetic mute Easter egg, cross-{@code HeadID} banter,
 * and autonomous agency safety locks.
 */
class AutomatonHeadTest {

    @Test
    void sharedConsciousnessSyncsAcrossReplicasWithSameHeadId() {
        SharedConsciousnessRegistry reg = new SharedConsciousnessRegistry();
        SharedHeadMind original = reg.getOrCreate("unit-07");
        SharedHeadMind replica = reg.getOrCreate("UNIT-07");
        assertSame(original, replica);

        assertTrue(original.markBountyComplete(SelfTestBounty.OFFSET_ZERO, 100L));
        assertFalse(replica.markBountyComplete(SelfTestBounty.OFFSET_ZERO, 120L));
        assertEquals(24.0, replica.echolocationRange(), 1e-6);
        assertEquals(1, replica.blackBox().size());
    }

    @Test
    void selfTestBountiesAccumulateOnExactMatchAndDecayOnWrongWiring() {
        SelfTestBounty bounty = SelfTestBounty.SUM_BRIDGE;
        BountyPins pins = AutomatonHeadLogic.sampleBountyPins(bounty, 200L);
        double answer = bounty.expectedAnswer(pins.testA(), pins.testB());

        double prog = 0.0;
        boolean completed = false;
        for (int i = 0; i < 8; i++) {
            BountyStep step = AutomatonHeadLogic.stepBounty(bounty, pins.testA(), pins.testB(), answer, prog, 0.25);
            assertTrue(step.matchingNow());
            prog = step.nextProgress();
            completed = step.completedNow();
        }
        assertTrue(completed);
        assertEquals(1.0, prog, 1e-6);

        BountyStep wrong = AutomatonHeadLogic.stepBounty(bounty, pins.testA(), pins.testB(), answer + 50.0, 0.5, 0.25);
        assertFalse(wrong.matchingNow());
        assertTrue(wrong.nextProgress() < 0.5);
    }

    @Test
    void bsideGrooveDecoderRequiresCleanedCarrierAndRejectsRawJitter() {
        // Raw PhonographLogic.subCarrierSignal oscillates widely and must be smoothed first
        double raw1 = PhonographLogic.subCarrierSignal("minecraft:music_disc_5", 0.0);
        double raw2 = PhonographLogic.subCarrierSignal("minecraft:music_disc_5", 0.25);
        BsideDecodeStep jittered = AutomatonHeadLogic.stepBsideDecode(raw2, raw1, DiscBsideArchive.DISC_5, 3, 0);
        assertEquals(0, jittered.nextLockSteps(), "Uncleaned jumping subcarrier should reset decode lock");

        // Smoothed DC carrier (~24.0 for Disc 5, ~28.0 for otherside, ~44.0 for precipice) locks cleanly
        DiscBsideArchive tracking = null;
        int steps = 0;
        boolean decoded = false;
        for (int i = 0; i < AutomatonHeadLogic.BSIDE_LOCK_STEPS; i++) {
            BsideDecodeStep step = AutomatonHeadLogic.stepBsideDecode(24.1, 24.0, tracking, steps, 0);
            tracking = step.matchedDisc();
            steps = step.nextLockSteps();
            decoded = step.newlyDecoded();
        }
        assertEquals(DiscBsideArchive.DISC_5, tracking);
        assertTrue(decoded);

        assertEquals(DiscBsideArchive.OTHERSIDE, DiscBsideArchive.matchCleanedCarrier(28.0));
        assertEquals(DiscBsideArchive.PRECIPICE, DiscBsideArchive.matchCleanedCarrier(44.0));
        assertEquals(DiscBsideArchive.PIGSTEP, DiscBsideArchive.matchCleanedCarrier(48.0));
    }

    @Test
    void multiDayMuteEasterEggAndCrossHeadIdBanterWork() {
        String shortUnmute = AutomatonHeadLogic.evaluateUnmuteGreeting(100L);
        assertFalse(shortUnmute.contains("412"));

        String longUnmute = AutomatonHeadLogic.evaluateUnmuteGreeting(AutomatonHeadLogic.LONG_MUTE_EASTER_EGG_TICKS * 2);
        assertTrue(longUnmute.contains("2 day(s)"));
        assertTrue(longUnmute.contains("412"));

        assertNull(AutomatonHeadLogic.evaluatePeerBanter("UNIT-01", "UNIT-01", "hello", 100L));
        String banter = AutomatonHeadLogic.evaluatePeerBanter("UNIT-01", "UNIT-02", "hello", 100L);
        assertNotNull(banter);
        assertTrue(banter.contains("UNIT-01"));
    }

    @Test
    void agencyRespectsPermissionLockAndUnlockedPresets() {
        SharedHeadMind mind = new SharedHeadMind("UNIT-09");
        mind.markBountyComplete(SelfTestBounty.MODULO_PULSE, 10L);
        mind.markBountyComplete(SelfTestBounty.MEAN_SMOOTH, 20L);

        AgencyDecision locked = AutomatonHeadLogic.evaluateAgency(true, true, false, false, false, mind);
        assertEquals(0.0, locked.outA(), 1e-6);
        assertEquals(0.0, locked.outFreqHz(), 1e-6);

        AgencyDecision creeperArmed = AutomatonHeadLogic.evaluateAgency(true, true, false, false, true, mind);
        assertEquals(1.0, creeperArmed.outA(), 1e-6);
        assertEquals(28_000.0, creeperArmed.outFreqHz(), 1e-6);

        AgencyDecision wardenArmed = AutomatonHeadLogic.evaluateAgency(true, false, false, true, true, mind);
        assertEquals(12.0, wardenArmed.outFreqHz(), 1e-6);

        String screen = AutomatonHeadLogic.formatTerminalScreen(
                mind, CompanionMode.SENTINEL_ORBIT, true, false, null, 0.0);
        assertTrue(screen.contains("UNIT-09"));
        assertTrue(screen.contains("SENTINEL"));
    }
}
