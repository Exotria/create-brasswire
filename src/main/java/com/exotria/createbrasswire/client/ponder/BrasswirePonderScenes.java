package com.exotria.createbrasswire.client.ponder;

import com.exotria.createbrasswire.registry.ModBlocks;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Storyboards for Brasswire's 3 concise Create Ponder tutorials.
 */
public final class BrasswirePonderScenes {

    private BrasswirePonderScenes() {}

    /**
     * Tutorial 1: 3×3 Panels, Harmonic Dynamo &amp; Wiring Basics.
     */
    public static void panelsDynamoBasics(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("panels_dynamo_basics", "3×3 Panels, Dynamo & Wiring Basics");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos panelPos = util.grid().at(1, 1, 2);
        BlockPos dynamoPos = util.grid().at(3, 1, 2);

        scene.world().setBlock(panelPos, ModBlocks.WIRE_GATE.get().defaultBlockState(), false);
        scene.world().showSection(util.select().position(panelPos), Direction.DOWN);
        scene.idle(15);

        scene.overlay().showText(70)
                .text("Each 3×3 Panel hosts up to 9 compact micro-chips flashed from Blank Brass Chips with the Brass Toolgun.")
                .pointAt(util.vector().topOf(panelPos))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(75);

        scene.world().setBlock(dynamoPos, ModBlocks.HARMONIC_DYNAMO.get().defaultBlockState(), false);
        scene.world().showSection(util.select().position(dynamoPos), Direction.DOWN);
        scene.idle(15);

        scene.overlay().showText(75)
                .text("Drive a Harmonic Dynamo with Create rotation and wire a PID loop to lock a Pure Harmonic Field for Tier 3 machines.")
                .pointAt(util.vector().topOf(dynamoPos))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(20);

        Vec3 from = util.vector().centerOf(panelPos);
        Vec3 to = util.vector().centerOf(dynamoPos);
        scene.overlay().showLine(PonderPalette.OUTPUT, from, to, 65);
        scene.idle(70);

        scene.overlay().showText(65)
                .text("Right-click ports with the Brass Toolgun to connect wires — scroll or open the Radial Wheel to switch modes.")
                .pointAt(util.vector().centerOf(2, 1, 2))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(70);
        scene.markAsFinished();
    }

    /**
     * Tutorial 2: Cockpit Flight Loop (Pod Controller + GPS + Thrusters).
     */
    public static void cockpitFlightLoop(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("cockpit_flight_loop", "Cockpit Flight Loop");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos seatPos = util.grid().at(2, 1, 2);
        BlockPos panelPos = util.grid().at(2, 1, 1);
        BlockPos thrusterL = util.grid().at(1, 1, 3);
        BlockPos thrusterR = util.grid().at(3, 1, 3);

        scene.world().setBlock(seatPos, ModBlocks.BUCKET_SEAT.get().defaultBlockState(), false);
        scene.world().setBlock(panelPos, ModBlocks.WIRE_GATE.get().defaultBlockState(), false);
        scene.world().setBlock(thrusterL, ModBlocks.BRASS_LINEAR_THRUSTER.get().defaultBlockState(), false);
        scene.world().setBlock(thrusterR, ModBlocks.BRASS_LINEAR_THRUSTER.get().defaultBlockState(), false);
        scene.world().showSection(util.select().fromTo(1, 1, 1, 3, 1, 3), Direction.DOWN);
        scene.idle(20);

        scene.overlay().showText(70)
                .text("Link a Pod Controller chip to any Cockpit Seat to capture W/A/S/D, Space, Shift & pitch/yaw inputs.")
                .pointAt(util.vector().topOf(seatPos))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(75);

        scene.overlay().showLine(PonderPalette.INPUT, util.vector().centerOf(seatPos), util.vector().centerOf(panelPos), 65);
        scene.overlay().showLine(PonderPalette.OUTPUT, util.vector().centerOf(panelPos), util.vector().centerOf(thrusterL), 65);
        scene.overlay().showLine(PonderPalette.OUTPUT, util.vector().centerOf(panelPos), util.vector().centerOf(thrusterR), 65);

        scene.overlay().showText(75)
                .text("Route pilot commands through GPS, Gyro & PID chips straight into Survival Linear or Vector Thrusters for rock-steady flight!")
                .pointAt(util.vector().topOf(thrusterL))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);
        scene.markAsFinished();
    }

    /**
     * Tutorial 3: Master Screen Spanning &amp; Touchscreen Pass-Through.
     */
    public static void masterScreenSpanning(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("master_screen_spanning", "Master Screen Spanning");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos s0 = util.grid().at(1, 1, 2);
        BlockPos s1 = util.grid().at(2, 1, 2);
        BlockPos s2 = util.grid().at(3, 1, 2);
        BlockPos s3 = util.grid().at(1, 2, 2);
        BlockPos s4 = util.grid().at(2, 2, 2);
        BlockPos s5 = util.grid().at(3, 2, 2);

        scene.world().setBlock(s0, ModBlocks.WIRE_TOUCHSCREEN.get().defaultBlockState(), false);
        scene.world().showSection(util.select().position(s0), Direction.DOWN);
        scene.idle(15);

        scene.overlay().showText(65)
                .text("Place a Wire Screen or Wire Touchscreen and wire its inputs — it becomes the Master block.")
                .pointAt(util.vector().centerOf(s0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(70);

        for (BlockPos p : new BlockPos[]{s1, s2, s3, s4, s5}) {
            scene.world().setBlock(p, ModBlocks.WIRE_TOUCHSCREEN.get().defaultBlockState(), false);
        }
        scene.world().showSection(util.select().fromTo(1, 1, 2, 3, 2, 2), Direction.NORTH);
        scene.idle(15);

        scene.overlay().showOutline(PonderPalette.GREEN, "span", util.select().fromTo(1, 1, 2, 3, 2, 2), 75);
        scene.overlay().showText(80)
                .text("Adjacent unwired screens auto-span into one crisp multi-block canvas — clicks anywhere on the wall pass straight through to the Master!")
                .pointAt(util.vector().centerOf(s4))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(85);
        scene.markAsFinished();
    }
}
