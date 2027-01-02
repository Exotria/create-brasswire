package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.sensor.ContactSensorLogic;
import com.exotria.createbrasswire.core.sensor.ContactSensorLogic.ContactSample;
import com.exotria.createbrasswire.core.sensor.ContactSensorLogic.LatchState;
import com.exotria.createbrasswire.core.value.TargetRef;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link ContactSensorLogic} backing the Redstone-silent
 * {@code Brass Pressure Plate} and {@code Brass Tripwire Hook}.
 */
class ContactSensorsTest {

    @Test
    void visitorLatchHoldsNameAcrossSprintAndClearsAfterHoldTicks() {
        LatchState latch = new LatchState();
        TargetRef exo = TargetRef.ofEntity(UUID.randomUUID(), "minecraft:overworld", "Exo");
        latch.recordContact(new ContactSample(exo, "Exo", true, false, 1, 0, 3.0), 100);

        assertTrue(latch.isOutputActive());
        assertEquals("Exo", latch.lastName());
        assertTrue(latch.isPlayer());
        assertFalse(latch.isHostile());
        assertEquals(3.0, latch.tripDistance(), 1e-6);

        // Player steps off -> liveCount drops to 0, but visitor latch holds for 100 ticks
        assertFalse(latch.tickWhenVacant(40));
        assertTrue(latch.isOutputActive());
        assertEquals(0, latch.liveCount());
        assertEquals("Exo", latch.lastName());
        assertEquals(60, latch.holdRemaining());

        // Remaining 60 ticks elapse -> latch expires cleanly and returns true
        assertTrue(latch.tickWhenVacant(60));
        assertFalse(latch.isOutputActive());
        assertEquals("", latch.lastName());
        assertFalse(latch.occupant().isValid());
        assertEquals(0.0, latch.tripDistance(), 1e-6);
    }

    @Test
    void clearLatchAndHoldTickClampingWork() {
        LatchState latch = new LatchState();
        latch.recordContact(new ContactSample(
                TargetRef.ofEntity(UUID.randomUUID(), "minecraft:overworld", "Frank the Volunteer"),
                "Frank the Volunteer", false, true, 2, 12, 5.0), 200);
        assertEquals(12, latch.totalItemCount());
        assertTrue(latch.isHostile());

        assertTrue(latch.clearLatch());
        assertFalse(latch.isOutputActive());
        assertFalse(latch.clearLatch());

        assertEquals(0, ContactSensorLogic.clampHoldTicks(-10));
        assertEquals(1200, ContactSensorLogic.clampHoldTicks(9999));
        assertEquals(100, ContactSensorLogic.clampHoldTicks(Double.NaN));
    }
}
