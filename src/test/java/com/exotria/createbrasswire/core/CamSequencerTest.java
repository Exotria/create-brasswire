package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamSpan;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.PlaybackMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.ScrubMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackInterpolation;
import com.exotria.createbrasswire.core.sequencer.CamSequencerEngine;
import com.exotria.createbrasswire.core.sequencer.CamSequencerEngine.EvalOutput;
import com.exotria.createbrasswire.core.sequencer.CamSequencerEngine.RuntimeState;
import com.exotria.createbrasswire.core.sequencer.CamSequencerPunchcardCodec;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for {@link CamSequencerData}, {@link CamSequencerEngine}, and
 * {@link CamSequencerPunchcardCodec} (Slice A of the Brass Cam-Drum / Timeline Sequencer).
 */
class CamSequencerTest {

    private static WireEvaluationContext ctx(
            long tick,
            Map<String, WireValue> inputs,
            Set<String> unloaded,
            AtomicBoolean nextTickFlag
    ) {
        return new WireEvaluationContext() {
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
                return unloaded.contains(inputPortId);
            }

            @Override
            public boolean hasAnyUnloadedInput() {
                return !unloaded.isEmpty();
            }

            @Override
            public void requestNextTick() {
                if (nextTickFlag != null) {
                    nextTickFlag.set(true);
                }
            }
        };
    }

    @Test
    void spanPaintingSplittingCoalescingAndValueEditing() {
        CamSequencerData data = CamSequencerData.emptyDefault();
        assertTrue(data.isDefaultEmpty());
        assertEquals(4, data.trackCount());
        assertEquals(16, data.stepCount());

        // Paint span [2..6] with 1.0, then split middle [4..4] -> [2..3], [5..6]
        data = data.paintSpan(0, 2, 6, 1.0);
        assertFalse(data.isDefaultEmpty());
        assertEquals(List.of(new CamSpan(2, 6, 1.0)), data.track(0).spans());

        data = data.eraseSpan(0, 4, 4);
        assertEquals(List.of(new CamSpan(2, 3, 1.0), new CamSpan(5, 6, 1.0)), data.track(0).spans());

        // Repainting [4..4] with 1.0 coalesces back into [2..6]
        data = data.toggleStep(0, 4);
        assertEquals(List.of(new CamSpan(2, 6, 1.0)), data.track(0).spans());

        // Overwriting [3..4] with a distinct numeric keyframe value 90.0 splits cleanly
        data = data.paintSpan(0, 3, 4, 90.0);
        assertEquals(List.of(
                new CamSpan(2, 2, 1.0),
                new CamSpan(3, 4, 90.0),
                new CamSpan(5, 6, 1.0)
        ), data.track(0).spans());

        // Updating span value at step 4 updates entire [3..4] span
        data = data.setSpanValueAt(0, 4, 45.5);
        assertEquals(45.5, data.track(0).spanAt(3).value(), 1e-9);
        assertEquals(45.5, data.track(0).spanAt(4).value(), 1e-9);
    }

    @Test
    void trackStepAndLinearInterpolationHandlePlateausKeyframesAndLoopWrap() {
        CamSequencerData data = CamSequencerData.emptyDefault()
                .withStepCount(8)
                .withTrackInterpolation(0, TrackInterpolation.STEP)
                .paintSpan(0, 1, 3, 128.0)
                .withTrackInterpolation(1, TrackInterpolation.LINEAR)
                .paintSpan(1, 0, 0, 0.0)
                .paintSpan(1, 4, 4, 100.0);

        // STEP track
        assertEquals(0.0, data.track(0).evaluate(0.9, 8, false), 1e-9);
        assertEquals(128.0, data.track(0).evaluate(1.0, 8, false), 1e-9);
        assertEquals(128.0, data.track(0).evaluate(3.9, 8, false), 1e-9);
        assertEquals(0.0, data.track(0).evaluate(4.0, 8, false), 1e-9);

        // LINEAR track (non-wrapping: ramps 0->100 on [0..4], holds 100 on [4..7])
        assertEquals(0.0, data.track(1).evaluate(0.0, 8, false), 1e-9);
        assertEquals(50.0, data.track(1).evaluate(2.0, 8, false), 1e-9);
        assertEquals(100.0, data.track(1).evaluate(4.0, 8, false), 1e-9);
        assertEquals(100.0, data.track(1).evaluate(6.0, 8, false), 1e-9);

        // LINEAR track (loop-wrapping: ramps 100->0 across [4..8])
        assertEquals(50.0, data.track(1).evaluate(6.0, 8, true), 1e-9);
        assertEquals(25.0, data.track(1).evaluate(7.0, 8, true), 1e-9);

        // LINEAR multi-step hold plateau [1..2]=20 -> [6..7]=60
        CamSequencerData plateau = CamSequencerData.emptyDefault()
                .withStepCount(8)
                .withTrackInterpolation(0, TrackInterpolation.LINEAR)
                .paintSpan(0, 1, 2, 20.0)
                .paintSpan(0, 6, 7, 60.0);
        assertEquals(10.0, plateau.track(0).evaluate(0.5, 8, false), 1e-9);
        assertEquals(20.0, plateau.track(0).evaluate(1.5, 8, false), 1e-9);
        assertEquals(40.0, plateau.track(0).evaluate(4.0, 8, false), 1e-9);
        assertEquals(60.0, plateau.track(0).evaluate(6.5, 8, false), 1e-9);
    }

    @Test
    void loopOneShotPingPongReverseAndChainingWorkWithZeroIdleTicks() {
        // 1. One-Shot chaining: Sequencer A (Finished) -> Sequencer B (Play)
        CamSequencerData seqA = CamSequencerData.emptyDefault()
                .withStepCount(4)
                .withIntervalTicks(2)
                .withPlaybackMode(PlaybackMode.ONE_SHOT)
                .paintSpan(0, 0, 1, 10.0)
                .paintSpan(0, 2, 3, 20.0);
        CamSequencerData seqB = CamSequencerData.emptyDefault()
                .withStepCount(4)
                .withIntervalTicks(2)
                .withPlaybackMode(PlaybackMode.ONE_SHOT)
                .paintSpan(0, 0, 3, 99.0);

        RuntimeState stA = new RuntimeState();
        RuntimeState stB = new RuntimeState();
        AtomicBoolean reqA = new AtomicBoolean();
        AtomicBoolean reqB = new AtomicBoolean();

        // Idle before Play: 0 ticks requested
        EvalOutput idleA = CamSequencerEngine.evaluate(seqA, stA, ctx(0, Map.of(), Set.of(), reqA));
        assertFalse(idleA.running());
        assertFalse(idleA.finished());
        assertFalse(reqA.get(), "Idle sequencer must request zero ticks");

        // Trigger Seq A on tick 1 (1-tick pulse), then drop Play on tick 2
        EvalOutput outA = CamSequencerEngine.evaluate(seqA, stA, ctx(1, Map.of("Play", WireValue.ONE), Set.of(), reqA));
        assertTrue(outA.running());
        assertEquals(0, outA.activeStep());
        assertEquals(10.0, outA.trackOutput(0), 1e-9);

        boolean bTriggered = false;
        for (long t = 2; t <= 12; t++) {
            reqA.set(false);
            outA = CamSequencerEngine.evaluate(seqA, stA, ctx(t, Map.of("Play", WireValue.ZERO), Set.of(), reqA));
            Map<String, WireValue> bInputs = outA.finished() ? Map.of("Play", WireValue.ONE) : Map.of("Play", WireValue.ZERO);
            EvalOutput outB = CamSequencerEngine.evaluate(seqB, stB, ctx(t, bInputs, Set.of(), reqB));
            if (t == 9) {
                // 4 steps * 2 ticks = 8 ticks after start (t=1 -> t=9)
                assertTrue(outA.finished(), "Expected Finished pulse on tick 9");
                assertFalse(outA.running());
                assertTrue(reqA.get(), "Must schedule 1 tick to clear Finished pulse");
                assertTrue(outB.running(), "Sequencer B must start immediately on A.Finished pulse");
                assertEquals(99.0, outB.trackOutput(0), 1e-9);
                bTriggered = true;
            } else if (t >= 10) {
                assertFalse(outA.finished(), "Finished pulse must clear after 1 tick");
                assertFalse(reqA.get(), "Completed One-Shot must sleep at 0 TPS");
            }
        }
        assertTrue(bTriggered);

        // 2. Ping-Pong visits 0, 1, 2, 3, 2, 1, 0 with equal step durations and Finished on full cycle
        CamSequencerData pingPong = CamSequencerData.emptyDefault()
                .withStepCount(4)
                .withIntervalTicks(1)
                .withPlaybackMode(PlaybackMode.PING_PONG);
        RuntimeState ppState = new RuntimeState();
        List<Integer> visited = new ArrayList<>();
        boolean sawCycleFinish = false;
        for (long t = 1; t <= 7; t++) {
            EvalOutput o = CamSequencerEngine.evaluate(pingPong, ppState, ctx(t, Map.of("Play", WireValue.ONE), Set.of(), new AtomicBoolean()));
            visited.add(o.activeStep());
            if (t == 7) {
                sawCycleFinish = o.finished();
            }
        }
        assertEquals(List.of(0, 1, 2, 3, 2, 1, 0), visited);
        assertTrue(sawCycleFinish);

        // 3. Reverse visits 0, 3, 2, 1, 0 cleanly after Reset
        CamSequencerData rev = CamSequencerData.emptyDefault()
                .withStepCount(4)
                .withIntervalTicks(1)
                .withPlaybackMode(PlaybackMode.REVERSE);
        RuntimeState revState = new RuntimeState();
        List<Integer> revVisited = new ArrayList<>();
        for (long t = 1; t <= 5; t++) {
            EvalOutput o = CamSequencerEngine.evaluate(rev, revState, ctx(t, Map.of("Play", WireValue.ONE), Set.of(), new AtomicBoolean()));
            revVisited.add(o.activeStep());
        }
        assertEquals(List.of(0, 3, 2, 1, 0), revVisited);
    }

    @Test
    void scrubPositionalModeTempoOverrideUnloadFreezeAndManualTransport() {
        CamSequencerData data = CamSequencerData.emptyDefault()
                .withStepCount(5)
                .withIntervalTicks(10)
                .withTrackInterpolation(0, TrackInterpolation.LINEAR)
                .paintSpan(0, 0, 0, 0.0)
                .paintSpan(0, 4, 4, 100.0);

        // 1. Scrub in NORMALIZED_0_1 mode sleeps at 0 TPS
        RuntimeState scrubState = new RuntimeState();
        AtomicBoolean req = new AtomicBoolean();
        EvalOutput sHalf = CamSequencerEngine.evaluate(data, scrubState, ctx(1, Map.of("Scrub", WireValue.ofNumber(0.5)), Set.of(), req));
        assertTrue(sHalf.scrubPositional());
        assertFalse(sHalf.running());
        assertFalse(req.get(), "Positional Scrub mode must sleep at 0 TPS");
        assertEquals(2, sHalf.activeStep());
        assertEquals(50.0, sHalf.trackOutput(0), 1e-9);

        // Scrub in STEP_INDEX mode maps raw step indices directly
        CamSequencerData stepScrub = data.withScrubMode(ScrubMode.STEP_INDEX);
        EvalOutput sIdx = CamSequencerEngine.evaluate(stepScrub, scrubState, ctx(2, Map.of("Scrub", WireValue.ofNumber(3.0)), Set.of(), req));
        assertEquals(3, sIdx.activeStep());
        assertEquals(75.0, sIdx.trackOutput(0), 1e-9);

        // 2. Live IntervalTicks modulation + chunk-unload freeze
        RuntimeState runState = new RuntimeState();
        CamSequencerEngine.evaluate(data, runState, ctx(1, Map.of("Play", WireValue.ONE, "IntervalTicks", WireValue.ofNumber(2)), Set.of(), req));
        EvalOutput step1 = CamSequencerEngine.evaluate(data, runState, ctx(3, Map.of("Play", WireValue.ONE, "IntervalTicks", WireValue.ofNumber(2)), Set.of(), req));
        assertEquals(1, step1.activeStep());
        assertEquals(25.0, step1.trackOutput(0), 1e-9);

        // Freeze across unloaded input for 50 ticks -> zero jump on reload
        req.set(false);
        EvalOutput frozen = CamSequencerEngine.evaluate(data, runState, ctx(53, Map.of("Play", WireValue.ONE, "IntervalTicks", WireValue.ofNumber(2)), Set.of("Play"), req));
        assertFalse(frozen.running());
        assertFalse(req.get());
        assertEquals(1, frozen.activeStep());
        assertEquals(25.0, frozen.trackOutput(0), 1e-9);

        EvalOutput resumed = CamSequencerEngine.evaluate(data, runState, ctx(55, Map.of("Play", WireValue.ONE, "IntervalTicks", WireValue.ofNumber(2)), Set.of(), req));
        assertEquals(2, resumed.activeStep());
        assertEquals(50.0, resumed.trackOutput(0), 1e-9);

        // 3. Inline GUI manual transport runs without Play pin wired and Reset stops it
        RuntimeState manual = new RuntimeState();
        manual.startManualPlayback(data);
        EvalOutput m1 = CamSequencerEngine.evaluate(data, manual, ctx(1, Map.of(), Set.of(), req));
        assertTrue(m1.running());
        EvalOutput mReset = CamSequencerEngine.evaluate(data, manual, ctx(2, Map.of("Reset", WireValue.ONE), Set.of(), req));
        assertFalse(mReset.running());
        assertEquals(0, mReset.activeStep());
    }

    @Test
    void punchcardCodecRoundTripsFull8x32AndImportsLegacyNumericMacroCards() {
        CamSequencerData original = CamSequencerData.emptyDefault()
                .withTrackCount(8)
                .withStepCount(32)
                .withIntervalTicks(6)
                .withPlaybackMode(PlaybackMode.PING_PONG)
                .withScrubMode(ScrubMode.STEP_INDEX)
                .withTrackName(0, "Airlock Door")
                .withTrackInterpolation(0, TrackInterpolation.LINEAR)
                .paintSpan(0, 0, 0, 0.0)
                .paintSpan(0, 15, 18, 90.5)
                .paintSpan(0, 31, 31, -45.25)
                .withTrackName(7, "Claxon")
                .paintSpan(7, 2, 5, 1.0)
                .paintSpan(7, 20, 22, 1.0);

        PunchcardData exported = CamSequencerPunchcardCodec.exportToPunchcard(original, "Airlock Sequence", 0x22D3EE);
        assertTrue(exported.isMacro());
        assertTrue(CamSequencerPunchcardCodec.isCamSequenceCard(exported));
        assertEquals(8, exported.slotCount(), "Full 8x32 sequence must fit cleanly within an 8-slot Punchcard");

        CamSequencerData restored = CamSequencerPunchcardCodec.importFromPunchcard(exported);
        assertNotNull(restored);
        assertEquals(original, restored);

        // Legacy numeric Macro card (2 tracks x 4 steps) imports cleanly and coalesces contiguous equal values
        PunchcardData legacyMacro = PunchcardData.macro(
                "Belt Macro",
                0xD97706,
                List.of(
                        WireValue.ofNumber(64), WireValue.ZERO,
                        WireValue.ofNumber(64), WireValue.ofNumber(1),
                        WireValue.ZERO, WireValue.ofNumber(1),
                        WireValue.ofNumber(-32), WireValue.ZERO
                ),
                2,
                15
        );
        assertFalse(CamSequencerPunchcardCodec.isCamSequenceCard(legacyMacro));
        CamSequencerData importedLegacy = CamSequencerPunchcardCodec.importFromPunchcard(legacyMacro);
        assertNotNull(importedLegacy);
        assertEquals(2, importedLegacy.trackCount());
        assertEquals(4, importedLegacy.stepCount());
        assertEquals(15, importedLegacy.intervalTicks());
        assertEquals(List.of(new CamSpan(0, 1, 64.0), new CamSpan(3, 3, -32.0)), importedLegacy.track(0).spans());
        assertEquals(List.of(new CamSpan(1, 2, 1.0)), importedLegacy.track(1).spans());

        // Blank and corrupted cards are safely rejected
        assertNull(CamSequencerPunchcardCodec.importFromPunchcard(PunchcardData.BLANK));
        assertNull(CamSequencerPunchcardCodec.importFromPunchcard(
                PunchcardData.corrupted("Locked", 0xFF0000, 42.0, PunchcardData.CorruptionMode.OFFSET, 1.0)));
    }

    @Test
    void chipCatalogRegistersCamDrumSequencerAsTier2TimingChip() {
        var entry = com.exotria.createbrasswire.core.tool.ChipCatalog.byIdOrNull("chip:cam_sequencer");
        assertNotNull(entry, "chip:cam_sequencer must be registered in ChipCatalog");
        assertEquals("Cam-Drum Sequencer", entry.displayName());
        assertEquals(com.exotria.createbrasswire.core.tool.ChipTier.TIER_2, entry.tier());
        assertEquals(com.exotria.createbrasswire.core.tool.ChipCategory.TIMING_CONTROL, entry.category());
        assertEquals("cam_sequencer", entry.slotKindId());
        assertEquals("cam_sequencer_icon", entry.spriteKey());
    }
}
