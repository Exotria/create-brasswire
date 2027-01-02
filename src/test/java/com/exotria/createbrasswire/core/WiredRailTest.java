package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.sensor.WiredRailLogic;
import com.exotria.createbrasswire.core.sensor.WiredRailLogic.CartTelemetry;
import com.exotria.createbrasswire.core.sensor.WiredRailLogic.RailLatchState;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link WiredRailLogic} backing the bidirectional {@code Wired Brass Rail}.
 */
class WiredRailTest {

    @Test
    void turnSwitchResolvesAllCardinalLeftStraightRightCurves() {
        assertEquals("NORTH_SOUTH", WiredRailLogic.resolveSwitchedShapeName("north", 0));
        assertEquals("SOUTH_WEST", WiredRailLogic.resolveSwitchedShapeName("north", -1));
        assertEquals("SOUTH_EAST", WiredRailLogic.resolveSwitchedShapeName("north", 1));

        assertEquals("EAST_WEST", WiredRailLogic.resolveSwitchedShapeName("east", 0));
        assertEquals("NORTH_WEST", WiredRailLogic.resolveSwitchedShapeName("east", -1));
        assertEquals("SOUTH_WEST", WiredRailLogic.resolveSwitchedShapeName("east", 1));
    }

    @Test
    void throttleAndDirectionalEjectOffsetsAreConsistent() {
        Vec3d fwdNorth = WiredRailLogic.computeLaunchVelocity(0, -1, 1.0);
        assertEquals(0.0, fwdNorth.x(), 1e-6);
        assertEquals(-0.40, fwdNorth.z(), 1e-6);

        Vec3d revNorth = WiredRailLogic.computeLaunchVelocity(0, -1, -0.5);
        assertEquals(0.20, revNorth.z(), 1e-6);

        // Facing North (0, -1): Right (+1) is East (+X), Left (-1) is West (-X)
        Vec3d rightEject = WiredRailLogic.computeEjectOffset(0, -1, 1);
        Vec3d leftEject = WiredRailLogic.computeEjectOffset(0, -1, -1);
        assertTrue(rightEject.x() > 0.9);
        assertTrue(leftEject.x() < -0.9);
    }

    @Test
    void railTelemetryLatchTracksContraptionAndPassengerThenExpires() {
        RailLatchState latch = new RailLatchState();
        TargetRef cart = TargetRef.ofEntity(UUID.randomUUID(), "minecraft:overworld", "Minecart");
        TargetRef rider = TargetRef.ofEntity(UUID.randomUUID(), "minecraft:overworld", "Mike");

        latch.recordCart(new CartTelemetry(
                cart, "create:contraption", 7.5, new Vec3d(0, 0, -0.375), 0.75,
                true, rider, "Mike", "minecraft:player", true, false
        ), 60);

        assertTrue(latch.isOutputActive());
        assertEquals("create:contraption", latch.cartType());
        assertEquals("Mike", latch.passengerName());
        assertTrue(latch.isPlayer());
        assertEquals(0.75, latch.fillRatio(), 1e-6);

        assertFalse(latch.tickVacant(30));
        assertTrue(latch.isOutputActive());
        assertTrue(latch.tickVacant(30));
        assertFalse(latch.isOutputActive());
        assertEquals("", latch.cartType());
    }
}
