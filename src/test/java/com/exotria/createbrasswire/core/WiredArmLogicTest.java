package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.arm.WiredArmLogic;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.ArmMode;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.ContainerSlotCandidate;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.IkJoints;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.SlewResult;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.sensor.BreachFifoQueue;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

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

    @Test
    void containerToBlockSupplySelectionHonorsFilterAndSkipsNonBlockItems() {
        List<ContainerSlotCandidate> mixedChest = List.of(
                new ContainerSlotCandidate(0, "minecraft:iron_ingot", false),
                new ContainerSlotCandidate(1, "minecraft:cobblestone", true, List.of("c:cobblestones")),
                new ContainerSlotCandidate(2, "create:brass_casing", true),
                new ContainerSlotCandidate(3, "minecraft:oak_planks", true, List.of("minecraft:planks")),
                new ContainerSlotCandidate(4, "minecraft:bedrock", false) // arm_immovable -> placeableBlockItem=false
        );

        // Unfiltered picks first placeable BlockItem (slot 1: cobblestone), skipping iron_ingot
        assertEquals(1, WiredArmLogic.selectBlockSupplySlot(mixedChest, MatchSpec.EMPTY));

        // Exact item filter picks matching BlockItem (slot 2: create:brass_casing)
        MatchSpec brassFilter = MatchSpec.ofItem("create:brass_casing");
        assertEquals(2, WiredArmLogic.selectBlockSupplySlot(mixedChest, brassFilter));

        // Tag filter picks first matching tagged BlockItem (slot 3: #minecraft:planks)
        MatchSpec planksTagFilter = MatchSpec.ofTag("minecraft:planks");
        assertEquals(3, WiredArmLogic.selectBlockSupplySlot(mixedChest, planksTagFilter));

        // Out-of-stock or non-placeable returns -1 (flags Blocked=1 rather than ripping up chest!)
        MatchSpec obsidianFilter = MatchSpec.ofItem("minecraft:obsidian");
        assertEquals(-1, WiredArmLogic.selectBlockSupplySlot(mixedChest, obsidianFilter));
        assertEquals(-1, WiredArmLogic.selectBlockSupplySlot(List.of(), MatchSpec.EMPTY));
    }

    @Test
    void breachFifoPlusArmWorldCoordsSimulatesMultiHoleHullAutoRepairLoop() {
        Vec3d armCenter = new Vec3d(100.5, 64.5, 200.5);
        Vec3d supplyChestWorld = new Vec3d(99.5, 64.5, 200.5);

        BreachFifoQueue breachQueue = new BreachFifoQueue();
        breachQueue.enqueueAll(List.of(
                new Vec3d(103.5, 65.5, 200.5),
                new Vec3d(103.5, 66.5, 200.5),
                new Vec3d(103.5, 65.5, 201.5)
        ));
        assertEquals(3, breachQueue.size());

        Vec3d armOffset = new Vec3d(0.0, 1.5, 0.0);
        List<GridPos> repairedBlockCells = new ArrayList<>();

        while (!breachQueue.isEmpty()) {
            // 1. Slew to supply chest (WorldCoords = true) and extract 1 hull block
            Vec3d chestOffset = WiredArmLogic.resolveTargetOffset(supplyChestWorld, armCenter, true, false);
            while (true) {
                SlewResult step = WiredArmLogic.slewStep(armOffset, chestOffset, false, 1.0, 0.0, 0.05);
                armOffset = step.nextPos();
                if (step.atTarget()) break;
            }
            assertEquals(-1.0, armOffset.x(), WiredArmLogic.AT_TARGET_EPSILON);
            assertEquals(new GridPos(99, 64, 200), new GridPos(
                    (int) Math.floor(armCenter.x() + armOffset.x()),
                    (int) Math.floor(armCenter.y() + armOffset.y()),
                    (int) Math.floor(armCenter.z() + armOffset.z())
            ));

            // 2. Slew with 3.0kg block mass to queue head BreachPos (WorldCoords = true) and place
            Vec3d holeWorld = breachQueue.headOrZero();
            Vec3d holeOffset = WiredArmLogic.resolveTargetOffset(holeWorld, armCenter, true, false);
            while (true) {
                SlewResult step = WiredArmLogic.slewStep(armOffset, holeOffset, false, 1.0, 3.0, 0.05);
                armOffset = step.nextPos();
                if (step.atTarget()) break;
            }
            repairedBlockCells.add(new GridPos(
                    (int) Math.floor(armCenter.x() + armOffset.x()),
                    (int) Math.floor(armCenter.y() + armOffset.y()),
                    (int) Math.floor(armCenter.z() + armOffset.z())
            ));

            // 3. Pulse [Adv] PopNext rising edge (0 -> 1 -> 0) to advance FIFO queue
            assertTrue(breachQueue.evaluateSignals(false, true));
            assertFalse(breachQueue.evaluateSignals(false, false));
        }

        assertEquals(3, repairedBlockCells.size());
        assertEquals(new GridPos(103, 65, 200), repairedBlockCells.get(0));
        assertEquals(new GridPos(103, 66, 200), repairedBlockCells.get(1));
        assertEquals(new GridPos(103, 65, 201), repairedBlockCells.get(2));
        assertTrue(breachQueue.isEmpty());
    }
}
