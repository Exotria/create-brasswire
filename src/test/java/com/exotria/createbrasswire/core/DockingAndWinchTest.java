package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.physics.DockingAndWinchMath;
import com.exotria.createbrasswire.core.physics.DockingCouplerRegistry;
import com.exotria.createbrasswire.core.physics.DockingCouplerRegistry.DockMatch;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link DockingAndWinchMath} and {@link DockingCouplerRegistry}.
 */
class DockingAndWinchTest {

    @AfterEach
    void tearDown() {
        DockingCouplerRegistry.clearAll();
    }

    @Test
    void dockingCouplersRequireBothLocksAndBridge8TypedUmbilicalChannels() {
        String dim = "minecraft:overworld";
        NodeAddr ship = NodeAddr.of(0, 64, 0, 0);
        NodeAddr dock = NodeAddr.of(1, 64, 0, 0);

        WireValue[] shipTx = DockingCouplerRegistry.emptyChannels();
        shipTx[0] = WireValue.ofString("CARGO_READY");
        shipTx[7] = WireValue.ofVector(1.0, 2.0, 3.0);

        WireValue[] dockTx = DockingCouplerRegistry.emptyChannels();
        dockTx[0] = WireValue.ofNumber(42.5);

        AtomicInteger dockNotified = new AtomicInteger();
        DockingCouplerRegistry.registerOrUpdate(
                dim, dock, new Vec3d(1.5, 64.5, 0.5), new Vec3d(-1, 0, 0),
                false, TargetRef.EMPTY, dockTx, dockNotified::incrementAndGet);
        DockingCouplerRegistry.registerOrUpdate(
                dim, ship, new Vec3d(0.5, 64.5, 0.5), new Vec3d(1, 0, 0),
                true, TargetRef.EMPTY, shipTx, () -> {});

        // Dock lock is false -> not docked yet
        assertFalse(DockingCouplerRegistry.resolveDock(dim, ship).docked());

        // Enable dock lock -> opposing faces within 1m lock & bridge all 8 typed channels
        DockingCouplerRegistry.registerOrUpdate(
                dim, dock, new Vec3d(1.5, 64.5, 0.5), new Vec3d(-1, 0, 0),
                true, TargetRef.EMPTY, dockTx, dockNotified::incrementAndGet);

        DockMatch fromShip = DockingCouplerRegistry.resolveDock(dim, ship);
        DockMatch fromDock = DockingCouplerRegistry.resolveDock(dim, dock);
        assertTrue(fromShip.docked());
        assertTrue(fromDock.docked());
        assertEquals(1.0, fromShip.alignment(), 1e-6);
        assertEquals(42.5, fromShip.rxChannels()[0].asNumber(), 1e-6);
        assertEquals("CARGO_READY", fromDock.rxChannels()[0].asString());
        assertEquals(WireValue.ofVector(1.0, 2.0, 3.0), fromDock.rxChannels()[7]);
    }

    @Test
    void winchReelsSmoothlyAndAppliesTautOrElasticHookeForce() {
        Vec3d anchor = new Vec3d(0, 70, 0);
        Vec3d loadBelow = new Vec3d(0, 62, 0); // 8m below anchor

        // Standard mode: length 10m > 8m -> slack (0 tension, 0 impulse)
        var slack = DockingAndWinchMath.stepWinch(anchor, loadBelow, Vec3d.ZERO, 10.0, 10.0, 0.25, false, 0.08, 0.25);
        assertEquals(0.0, slack.tension(), 1e-6);
        assertEquals(Vec3d.ZERO, slack.impulse());

        // Standard mode: length 4m < 8m -> upward pull (+Y) and reels smoothly
        var taut = DockingAndWinchMath.stepWinch(anchor, loadBelow, Vec3d.ZERO, 5.0, 4.0, 0.25, false, 0.08, 0.25);
        assertEquals(4.75, taut.nextLength(), 1e-6);
        assertTrue(taut.tension() > 0.0);
        assertTrue(taut.impulse().y() > 0.2);

        // Elastic spring mode: stiffer spring produces stronger restoring pull, still clamped <= WINCH_MAX_IMPULSE
        var soft = DockingAndWinchMath.stepWinch(anchor, loadBelow, Vec3d.ZERO, 4.0, 4.0, 0.25, true, 0.05, 0.1);
        var stiff = DockingAndWinchMath.stepWinch(anchor, loadBelow, Vec3d.ZERO, 4.0, 4.0, 0.25, true, 0.30, 0.1);
        assertTrue(stiff.impulse().y() > soft.impulse().y());
        assertTrue(stiff.impulse().y() <= DockingAndWinchMath.WINCH_MAX_IMPULSE + 1e-6);
    }
}
