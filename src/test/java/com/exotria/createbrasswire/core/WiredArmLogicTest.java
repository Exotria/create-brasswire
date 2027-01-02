package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.arm.WiredArmLogic;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.ArmMode;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.IkJoints;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.SlewResult;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WiredArmLogicTest {

    @Test
    void twoSegmentIkConvergesAccuratelyOnReachableTargets() {
        Vec3d target = new Vec3d(2.5, 2.0, 1.5);
        IkJoints ik = WiredArmLogic.solveIk(target, WiredArmLogic.BASE_MAX_REACH);
        assertTrue(ik.reachable());
        assertEquals(target.x(), ik.tipPos().x(), 1e-3);
        assertEquals(target.y(), ik.tipPos().y(), 1e-3);
        assertEquals(target.z(), ik.tipPos().z(), 1e-3);
        // Elbow-up solution puts elbow above midpoint
        assertTrue(ik.elbowPos().y() >= Math.min(ik.shoulderPos().y(), target.y()));
    }

    @Test
    void slewStepScalesVelocityByPayloadMassAndReportsLoadStrain() {
        Vec3d start = new Vec3d(0.0, 1.5, 0.0);
        Vec3d dest = new Vec3d(5.0, 1.5, 0.0);

        SlewResult empty = WiredArmLogic.slewStep(start, dest, false, 1.0, 0.0, 0.5);
        SlewResult heavy = WiredArmLogic.slewStep(start, dest, false, 1.0, 4.0, 0.5);

        assertTrue(empty.nextPos().x() > heavy.nextPos().x(), "Heavier payloads must slew slower");
        assertTrue(heavy.loadStrain() > empty.loadStrain());
        assertFalse(empty.atTarget());

        // High-speed upgrade reaches further and slews faster
        assertEquals(8.0, WiredArmLogic.maxReach(true), 1e-4);
        SlewResult fast = WiredArmLogic.slewStep(start, dest, true, 1.0, 0.0, 1.0);
        assertTrue(fast.atTarget());
        assertEquals(0.0, fast.positionError(), 1e-4);
    }

    @Test
    void targetReachClampAndSelfGrabGuardProtectArm() {
        Vec3d clamped = WiredArmLogic.clampTargetOffset(new Vec3d(20.0, 0.0, 0.0), 6.0);
        assertEquals(6.0, clamped.x(), 1e-4);
        assertTrue(WiredArmLogic.isSelfPosition(new GridPos(10, 64, 10), new GridPos(10, 64, 10)));
        assertFalse(WiredArmLogic.isSelfPosition(new GridPos(10, 64, 10), new GridPos(11, 64, 10)));
        assertEquals(ArmMode.BLOCK, ArmMode.fromId(1));
        assertEquals(ArmMode.SUBLEVEL_GRAPPLE, ArmMode.fromId(2));
    }
}
