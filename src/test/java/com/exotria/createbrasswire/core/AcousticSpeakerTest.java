package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry.Band;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry.Emitter;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry.RepelFamily;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AcousticSpeakerTest {

    @AfterEach
    void cleanup() {
        AcousticFieldRegistry.clearAll();
    }

    @Test
    void activeNoiseCancellationCancels180DegreeOpposingPhasesToZero() {
        Vec3d pos = new Vec3d(0, 64, 0);
        AcousticFieldRegistry.upsertEmitter("minecraft:overworld",
                new Emitter("spk1", pos, 440.0, 0.8, 0.0, 24.0, "", ""));
        AcousticFieldRegistry.upsertEmitter("minecraft:overworld",
                new Emitter("spk2", pos, 440.0, 0.8, 180.0, 24.0, "", ""));

        double netCancelled = AcousticFieldRegistry.computeNetAmplitudeAt("minecraft:overworld", pos, 440.0);
        assertEquals(0.0, netCancelled, 1e-6, "180-degree phase inversion must cancel cleanly to 0");

        // In-phase doubles amplitude
        AcousticFieldRegistry.upsertEmitter("minecraft:overworld",
                new Emitter("spk2", pos, 440.0, 0.8, 0.0, 24.0, "", ""));
        double netConstructive = AcousticFieldRegistry.computeNetAmplitudeAt("minecraft:overworld", pos, 440.0);
        assertEquals(1.6, netConstructive, 1e-6);
    }

    @Test
    void spectrumClassificationAndDerivativeUltrasoundThresholdsWorkCleanly() {
        assertEquals(Band.INFRASOUND, AcousticFieldRegistry.classifyBand(12.0, 0.8));
        assertEquals(Band.AUDIBLE, AcousticFieldRegistry.classifyBand(440.0, 0.8));
        assertEquals(Band.ULTRASOUND, AcousticFieldRegistry.classifyBand(24_000.0, 0.8));
        assertEquals(Band.SILENT, AcousticFieldRegistry.classifyBand(440.0, 0.0));

        assertEquals(RepelFamily.CREEPER, AcousticFieldRegistry.classifyRepelFamily(24_000.0));
        assertEquals(RepelFamily.UNDEAD, AcousticFieldRegistry.classifyRepelFamily(28_000.0));
        assertEquals(RepelFamily.ARTHROPOD, AcousticFieldRegistry.classifyRepelFamily(32_000.0));
        assertEquals(RepelFamily.PASSIVE, AcousticFieldRegistry.classifyRepelFamily(36_000.0));

        assertTrue(AcousticFieldRegistry.canShatterBrittle(40_000.0, 0.95));
        assertFalse(AcousticFieldRegistry.canShatterBrittle(24_000.0, 0.95));
        assertTrue(AcousticFieldRegistry.isUltrasonicCleanerActive(30_000.0, 0.75));
    }

    @Test
    void subterraneanInfrasonicTelegraphReachesAcross200MetersOfStone() {
        AcousticFieldRegistry.upsertEmitter("minecraft:overworld",
                new Emitter("mine_tx", new Vec3d(0, -40, 0), 10.0, 1.0, 0.0, 24.0, "deep-sos", "SOS: LOW HP"));
        var rx = AcousticFieldRegistry.receiveTelegraph("minecraft:overworld", "surface_rx", new Vec3d(180, 64, 0), "deep-sos");
        assertTrue(rx.active());
        assertEquals("SOS: LOW HP", rx.message());
        assertTrue(rx.signalStrength() > 0.1);
    }
}
