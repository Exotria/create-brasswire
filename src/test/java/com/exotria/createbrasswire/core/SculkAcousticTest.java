package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.sensor.SculkAcousticLogic;
import com.exotria.createbrasswire.core.sensor.SculkAcousticLogic.AcousticEvent;
import com.exotria.createbrasswire.core.sensor.SculkAcousticLogic.FourSlotBuffer;
import com.exotria.createbrasswire.core.sensor.SculkAcousticRegistry;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link SculkAcousticLogic} and {@link SculkAcousticRegistry}.
 */
class SculkAcousticTest {

    @AfterEach
    void tearDown() {
        SculkAcousticRegistry.clearAll();
    }

    @Test
    void classifiesInfrasoundAudibleAndUltrasoundBandsAndWardenHeartbeat() {
        assertTrue(SculkAcousticLogic.isInfrasound(SculkAcousticLogic.classifyFrequencyHz("minecraft:explode")));
        assertTrue(SculkAcousticLogic.isUltrasound(SculkAcousticLogic.classifyFrequencyHz("minecraft:shriek")));
        assertTrue(SculkAcousticLogic.isUltrasound(SculkAcousticLogic.classifyFrequencyHz("brasswire:ultrasonic_ping")));
        double step = SculkAcousticLogic.classifyFrequencyHz("minecraft:step");
        assertFalse(SculkAcousticLogic.isInfrasound(step));
        assertFalse(SculkAcousticLogic.isUltrasound(step));

        double calm = SculkAcousticLogic.computeWardenAgitation(0);
        double enraged = SculkAcousticLogic.computeWardenAgitation(150);
        assertEquals(0.0, calm, 1e-6);
        assertEquals(1.0, enraged, 1e-6);
        assertTrue(SculkAcousticLogic.isInfrasound(SculkAcousticLogic.computeWardenHeartbeatHz(enraged)));
        assertTrue(SculkAcousticLogic.computeWardenHeartbeatHz(enraged) > SculkAcousticLogic.computeWardenHeartbeatHz(calm));
    }

    @Test
    void fourSlotBufferHandlesConcurrentOverlappingEventsAndDecay() {
        FourSlotBuffer buf = new FourSlotBuffer();
        buf.push(new AcousticEvent("minecraft:step", new Vec3d(1, 0, 0), 1.0, 140.0, TargetRef.EMPTY, 0, 0), 8);
        buf.push(new AcousticEvent("minecraft:shriek", new Vec3d(2, 0, 0), 2.0, 28_500.0, TargetRef.EMPTY, 0, 0), 20);
        assertEquals(2, buf.activeCount());
        assertEquals("minecraft:shriek", buf.getSlot(0).soundName());
        assertEquals("minecraft:step", buf.getSlot(1).soundName());

        assertTrue(buf.tickDecay(8));
        assertEquals(1, buf.activeCount());
        assertNull(buf.getSlot(1));
        assertNotNull(buf.getSlot(0));
    }

    @Test
    void registryRespectsRangeAndWoolOcclusionPredicate() {
        AtomicInteger heard = new AtomicInteger();
        SculkAcousticRegistry.registerOrUpdate(
                "minecraft:overworld", NodeAddr.of(0, 64, 0, 0), new Vec3d(0, 64, 0), 16.0,
                ev -> heard.incrementAndGet());

        // Occluded by wool -> 0 delivered
        assertEquals(0, SculkAcousticRegistry.emitAcoustic(
                "minecraft:overworld", "minecraft:step", new Vec3d(5, 64, 0),
                140.0, TargetRef.EMPTY, 0, 0, (a, b) -> true));
        assertEquals(0, heard.get());

        // Clear line of sight within radius -> 1 delivered
        assertEquals(1, SculkAcousticRegistry.emitAcoustic(
                "minecraft:overworld", "minecraft:step", new Vec3d(5, 64, 0),
                140.0, TargetRef.EMPTY, 0, 0, (a, b) -> false));
        assertEquals(1, heard.get());
    }
}
