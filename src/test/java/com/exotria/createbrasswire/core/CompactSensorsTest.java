package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.sensor.CompactSensorMath;
import com.exotria.createbrasswire.core.sensor.CompactSensorMath.AccelReading;
import com.exotria.createbrasswire.core.sensor.CompactSensorMath.ClockReading;
import com.exotria.createbrasswire.core.sensor.CompactSensorMath.SunReading;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CompactSensorsTest {

    @Test
    void chronometerConvertsMinecraftDayTimeAndAlarmWindowAccurately() {
        // 0 ticks = 06:00 sunrise
        ClockReading sunrise = CompactSensorMath.computeClock(0L, 0.0, 200.0);
        assertEquals(0, sunrise.timeOfDay());
        assertEquals(6, sunrise.hour24());
        assertEquals(0, sunrise.minute());
        assertEquals(0L, sunrise.dayCount());
        assertTrue(sunrise.alarmActive());

        // 6000 ticks = 12:00 noon
        ClockReading noon = CompactSensorMath.computeClock(30_000L, 6000.0, 100.0);
        assertEquals(6000, noon.timeOfDay());
        assertEquals(12, noon.hour24());
        assertEquals(0, noon.minute());
        assertEquals(1L, noon.dayCount());
        assertTrue(noon.alarmActive());

        // Midnight wrap alarm (target 23950, window 100 -> active at tod=20)
        ClockReading wrap = CompactSensorMath.computeClock(24_020L, 23_950.0, 100.0);
        assertEquals(20, wrap.timeOfDay());
        assertTrue(wrap.alarmActive());

        // Disabled alarm (-1)
        assertFalse(CompactSensorMath.computeClock(0L, -1.0, 200.0).alarmActive());
    }

    @Test
    void sunVectorTracksSunriseNoonSunsetAndMidnight() {
        SunReading sunrise = CompactSensorMath.computeSun(0);
        assertEquals(0.0, sunrise.elevationDeg(), 1e-4);
        assertEquals(1.0, sunrise.sunUnitVec().x(), 1e-4);
        assertEquals(0.0, sunrise.sunUnitVec().y(), 1e-4);

        SunReading noon = CompactSensorMath.computeSun(6000);
        assertEquals(90.0, noon.elevationDeg(), 1e-4);
        assertEquals(0.0, noon.sunUnitVec().x(), 1e-4);
        assertEquals(1.0, noon.sunUnitVec().y(), 1e-4);

        SunReading sunset = CompactSensorMath.computeSun(12000);
        assertEquals(0.0, sunset.elevationDeg(), 1e-4);
        assertEquals(-1.0, sunset.sunUnitVec().x(), 1e-4);

        SunReading midnight = CompactSensorMath.computeSun(18000);
        assertEquals(-90.0, midnight.elevationDeg(), 1e-4);
        assertEquals(-1.0, midnight.sunUnitVec().y(), 1e-4);
    }

    @Test
    void accelerometerComputesGForceAndTriggersImpactAboveThreshold() {
        // Sudden 10 m/s stop in 0.25s = 40 m/s^2 ≈ 4.077 G -> impact!
        AccelReading crash = CompactSensorMath.computeAcceleration(
                new Vec3d(10.0, 0.0, 0.0),
                Vec3d.ZERO,
                0.25,
                2.5
        );
        assertEquals(-40.0, crash.accelMps2().x(), 1e-4);
        assertEquals(40.0 / CompactSensorMath.GRAVITY_MPS2, crash.gForce(), 1e-4);
        assertTrue(crash.impactTriggered());

        // Gentle 1 m/s acceleration over 1s = 0.10 G -> no impact
        AccelReading gentle = CompactSensorMath.computeAcceleration(
                Vec3d.ZERO,
                new Vec3d(0.0, 1.0, 0.0),
                1.0,
                2.5
        );
        assertFalse(gentle.impactTriggered());
    }

    @Test
    void compactSensorsRegisteredInChipCatalogWithExpectedTiers() {
        assertEquals(ChipTier.TIER_1, ChipCatalog.byIdOrNull("chip:chronometer").tier());
        assertEquals(ChipTier.TIER_1, ChipCatalog.byIdOrNull("chip:weather_sensor").tier());
        assertEquals(ChipTier.TIER_2, ChipCatalog.byIdOrNull("chip:accelerometer").tier());
        assertEquals(ChipTier.TIER_1, ChipCatalog.byIdOrNull("chip:target_inspect").tier());
    }
}
