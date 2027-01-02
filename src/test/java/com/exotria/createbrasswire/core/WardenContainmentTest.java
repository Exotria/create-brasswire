package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.resonance.WardenContainmentLogic;
import com.exotria.createbrasswire.core.resonance.WardenContainmentLogic.EntityMotionSample;
import com.exotria.createbrasswire.core.resonance.WardenContainmentLogic.RadarSummary;
import com.exotria.createbrasswire.core.resonance.WardenContainmentLogic.TranceStep;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WardenContainmentTest {

    @Test
    void infrasonicPacificationRequiresPrimedJarAndFourSecondHoldToCollapse() {
        // Unprimed jar pacifies visually but never collapses
        TranceStep unprimed = WardenContainmentLogic.stepTrance(true, false, 0.8, 0.0, 2.0);
        assertTrue(unprimed.pacified());
        assertEquals(0.0, unprimed.nextProgress(), 1e-4);
        assertFalse(unprimed.readyToCollapse());

        // Primed jar + 12 Hz infrasound completes in 4.0 seconds
        double prog = 0.0;
        for (int i = 0; i < 16; i++) {
            TranceStep s = WardenContainmentLogic.stepTrance(true, true, 0.75, prog, 0.25);
            prog = s.nextProgress();
            if (i == 15) {
                assertTrue(s.readyToCollapse());
            }
        }

        // Dropping infrasound decays trance cleanly
        TranceStep lostWave = WardenContainmentLogic.stepTrance(true, true, 0.1, 0.8, 1.0);
        assertFalse(lostWave.pacified());
        assertTrue(lostWave.nextProgress() < 0.8);
    }

    @Test
    void seismicRadarDetectsMovingEntitiesThroughWallsAndIgnoresStationary() {
        RadarSummary quiet = WardenContainmentLogic.summarizeSeismicMotion(
                List.of(new EntityMotionSample(new Vec3d(4, 64, 0), 0.005, 4.0)), 16.0);
        assertEquals(0, quiet.movingCount());
        assertEquals(0.0, quiet.vibrationLevel(), 1e-4);
        assertEquals(40, quiet.heartbeatPeriodTicks());

        RadarSummary active = WardenContainmentLogic.summarizeSeismicMotion(
                List.of(
                        new EntityMotionSample(new Vec3d(12, 64, 0), 0.15, 12.0),
                        new EntityMotionSample(new Vec3d(3, 64, 0), 0.25, 3.0)
                ), 16.0);
        assertEquals(2, active.movingCount());
        assertTrue(active.vibrationLevel() > 0.7);
        assertEquals(3.0, active.nearestDistance(), 1e-4);
        assertEquals(new Vec3d(3, 64, 0), active.nearestPos());
        assertTrue(active.heartbeatPeriodTicks() < 25);
    }
}
