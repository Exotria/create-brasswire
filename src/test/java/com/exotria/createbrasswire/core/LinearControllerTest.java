package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.kinetic.LinearControllerLogic;
import com.exotria.createbrasswire.core.kinetic.LinearControllerLogic.LinearStepResult;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LinearControllerTest {

    @Test
    void rpmToBlocksPerTickMatchesCreateConvertToLinearAndClamps() {
        assertEquals(64.0 / 512.0, LinearControllerLogic.rpmToBlocksPerTick(64.0), 1e-9);
        assertEquals(-32.0 / 512.0, LinearControllerLogic.rpmToBlocksPerTick(-32.0), 1e-9);
        assertEquals(0.49, LinearControllerLogic.rpmToBlocksPerTick(512.0), 1e-9);
        assertEquals(-0.49, LinearControllerLogic.rpmToBlocksPerTick(-512.0), 1e-9);
        assertEquals(0.0, LinearControllerLogic.rpmToBlocksPerTick(Double.NaN), 1e-9);
    }

    @Test
    void integratedApproachConvergesWithoutOvershoot() {
        double ext = 0.0;
        double rpm = 0.0;
        boolean atTarget = false;
        for (int tick = 0; tick < 200; tick++) {
            LinearStepResult step = LinearControllerLogic.computeStep(
                    ext, 5.0, 64.0, true, true, false, false, rpm);
            ext = step.nextExtension();
            rpm = step.commandRpm();
            atTarget = step.atTarget();
            assertTrue(ext <= 5.0 + 1e-6, "Must not overshoot target 5.0, got " + ext);
            if (atTarget) {
                break;
            }
        }
        assertTrue(atTarget, "Controller must reach TargetExtension = 5.0 within 200 ticks");
        assertEquals(5.0, ext, 1e-6);
        assertEquals(0.0, rpm, 1e-6);
    }

    @Test
    void invertDirectionReversesCommandSignAndStillConverges() {
        LinearStepResult step = LinearControllerLogic.computeStep(
                0.0, 4.0, 64.0, true, true, true, false, 0.0);
        assertTrue(step.commandRpm() < 0.0, "Inverted mode should command negative shaft RPM to extend");
        assertTrue(step.moving());

        // Simulated shaft spinning at commanded negative RPM advances positive extension when inverted
        LinearStepResult step2 = LinearControllerLogic.computeStep(
                step.nextExtension(), 4.0, 64.0, true, true, true, false, step.commandRpm());
        assertTrue(step2.nextExtension() > 0.0);
    }

    @Test
    void directActuatorFeedbackTrustsMeasuredOffsetWithoutDoubleIntegrating() {
        LinearStepResult step = LinearControllerLogic.computeStep(
                2.5, 6.0, 64.0, true, true, false, true, 64.0);
        // Should NOT add rpm/512 on top of measured offset
        assertEquals(2.5, step.nextExtension(), 1e-9);
        assertEquals(64.0, step.commandRpm(), 1e-9);
        assertFalse(step.atTarget());

        LinearStepResult arrived = LinearControllerLogic.computeStep(
                5.99, 6.0, 64.0, true, true, false, true, 16.0);
        assertTrue(arrived.atTarget());
        assertEquals(0.0, arrived.commandRpm(), 1e-9);
        assertEquals(5.99, arrived.nextExtension(), 1e-9);
    }

    @Test
    void disabledControllerCommandsZeroRpm() {
        LinearStepResult step = LinearControllerLogic.computeStep(
                1.0, 10.0, 64.0, false, true, false, false, 0.0);
        assertEquals(0.0, step.commandRpm(), 1e-9);
        assertFalse(step.moving());
        assertFalse(step.atTarget());
    }

    @Test
    void blockstateModelsRecipeAndLootTableExist() {
        Path res = Path.of("src/main/resources");
        assertTrue(Files.exists(res.resolve("assets/create_brasswire/blockstates/wired_linear_controller.json")));
        assertTrue(Files.exists(res.resolve("assets/create_brasswire/models/block/wired_linear_controller.json")));
        assertTrue(Files.exists(res.resolve("assets/create_brasswire/models/block/wired_linear_controller_active.json")));
        assertTrue(Files.exists(res.resolve("assets/create_brasswire/models/item/wired_linear_controller.json")));
        assertTrue(Files.exists(res.resolve("data/create_brasswire/recipe/wired_linear_controller.json")));
        assertTrue(Files.exists(res.resolve("data/create_brasswire/loot_table/blocks/wired_linear_controller.json")));
    }
}
