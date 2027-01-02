package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.phonograph.PhonographLogic;
import com.exotria.createbrasswire.core.phonograph.PhonographLogic.PlaybackStep;
import com.exotria.createbrasswire.core.phonograph.VinylRecordData;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PhonographTest {

    @Test
    void sixtySecondFourChannelRecordingStaysUnderTwoKilobytesAndInterpolatesSmoothly() {
        List<double[]> frames = new ArrayList<>(VinylRecordData.MAX_FRAMES);
        for (int i = 0; i < VinylRecordData.MAX_FRAMES; i++) {
            double t = i / (double) VinylRecordData.SAMPLE_RATE_HZ;
            frames.add(new double[]{
                    Math.sin(t * 0.5) * 100.0,
                    t * 2.0,
                    Math.cos(t * 0.25) * 50.0,
                    (i < 300) ? 0.0 : 1.0
            });
        }

        VinylRecordData data = VinylRecordData.encodeFromRawFrames("Flight Test", 0x52D868, "minecraft:music_disc_cat", frames);
        assertFalse(data.isBlank());
        assertEquals(60.0, data.durationSeconds(), 1e-6);
        assertTrue(data.payloadBytes() <= 2048, "Packed vinyl payload must stay strictly under 2 KB, got " + data.payloadBytes());
        assertTrue(data.keyframeCount() <= VinylRecordData.MAX_KEYFRAMES);

        // Midpoint sampling accuracy (linear ramp on Ch2 should be ~60.0 at t=30s)
        double[] mid = data.sampleAtProgress(0.5);
        assertEquals(60.0, mid[1], 1.5);
        assertEquals(Math.sin(15.0) * 100.0, mid[0], 3.0);

        // Start and end points match closely
        double[] start = data.sampleAtProgress(0.0);
        double[] end = data.sampleAtProgress(1.0);
        assertEquals(0.0, start[1], 0.2);
        assertEquals(119.8, end[1], 0.5);
        assertEquals(0.0, start[3], 0.05);
        assertEquals(1.0, end[3], 0.05);
    }

    @Test
    void playbackSupportsForwardReverseLoopAndTurntableScrub() {
        // Forward 1x on a 10s record advances by 0.005 per tick
        PlaybackStep fwd = PhonographLogic.stepPlayback(0.0, 10.0, true, false, 1.0, false, 0.0);
        assertEquals(0.005, fwd.nextProgress(), 1e-6);
        assertTrue(fwd.playing());
        assertFalse(fwd.finishedPulse());

        // Reaching end without loop finishes and stops
        PlaybackStep done = PhonographLogic.stepPlayback(0.998, 10.0, true, false, 1.0, false, 0.0);
        assertEquals(1.0, done.nextProgress(), 1e-6);
        assertFalse(done.playing());
        assertTrue(done.finishedPulse());

        // Looping wraps back near 0 and emits a 1-tick Finished pulse
        PlaybackStep looped = PhonographLogic.stepPlayback(0.998, 10.0, true, true, 1.0, false, 0.0);
        assertTrue(looped.nextProgress() < 0.01);
        assertTrue(looped.playing());
        assertTrue(looped.finishedPulse());

        // Reverse -2x decrements progress by 0.01 per tick
        PlaybackStep rev = PhonographLogic.stepPlayback(0.5, 10.0, true, false, -2.0, false, 0.0);
        assertEquals(0.49, rev.nextProgress(), 1e-6);
        assertTrue(rev.playing());

        // Scrub overrides Play cleanly (positional turntable scratching)
        PlaybackStep scrub = PhonographLogic.stepPlayback(0.1, 10.0, true, true, 1.0, true, 0.73);
        assertEquals(0.73, scrub.nextProgress(), 1e-6);
        assertFalse(scrub.playing());
    }

    @Test
    void vanillaMusicDiscBeatEnvelopeAndMakersSubCarrierAreDeterministic() {
        assertEquals(0x52D868, PhonographLogic.labelColorForDiscId("minecraft:music_disc_cat"));
        assertEquals(0xF5D042, PhonographLogic.labelColorForDiscId("minecraft:music_disc_13"));
        assertEquals(0xC83E4D, PhonographLogic.labelColorForDiscId("minecraft:music_disc_pigstep"));

        double beat0 = PhonographLogic.beatEnvelope("minecraft:music_disc_pigstep", 0.0);
        assertTrue(beat0 >= 0.0 && beat0 <= 1.0);

        double sub5 = PhonographLogic.subCarrierSignal("minecraft:music_disc_5", 1.25);
        double subRelic = PhonographLogic.subCarrierSignal("minecraft:music_disc_relic", 1.25);
        assertTrue(sub5 > 10.0 && subRelic > 20.0);
        assertNotEquals(sub5, subRelic);
        assertEquals(0.0, PhonographLogic.subCarrierSignal("", 1.25), 1e-9);
    }

    @Test
    void resurfacedVinylAssetsAndRecipesExist() {
        Path res = Path.of("src/main/resources");
        assertTrue(Files.exists(res.resolve("assets/create_brasswire/models/item/resurfaced_vinyl_disc.json")));
        assertTrue(Files.exists(res.resolve("assets/create_brasswire/textures/item/resurfaced_vinyl_disc.png")));
        assertTrue(Files.exists(res.resolve("data/create_brasswire/recipe/sandpaper_resurfaced_vinyl_disc.json")));
        assertTrue(Files.exists(res.resolve("data/create_brasswire/recipe/resurfaced_vinyl_disc.json")));
        assertTrue(Files.exists(res.resolve("assets/create_brasswire/blockstates/brass_phonograph.json")));
        assertTrue(Files.exists(res.resolve("assets/create_brasswire/models/block/brass_phonograph.json")));
        assertTrue(Files.exists(res.resolve("assets/create_brasswire/models/item/brass_phonograph.json")));
        assertTrue(Files.exists(res.resolve("data/create_brasswire/recipe/brass_phonograph.json")));
        assertTrue(Files.exists(res.resolve("data/create_brasswire/loot_table/blocks/brass_phonograph.json")));
    }
}
