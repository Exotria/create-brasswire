package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.kinetic.ServoStepperLogic;
import com.exotria.createbrasswire.core.kinetic.ServoStepperLogic.AngleStepResult;
import com.exotria.createbrasswire.core.kinetic.SpeedRegulatorLogic;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServoStepperTest {

    @Test
    void sanitizationAndClutchSlipLogicWorkCorrectly() {
        assertEquals(0.0, ServoStepperLogic.sanitizeAngle(Double.NaN), 1e-9);
        assertEquals(ServoStepperLogic.MAX_ANGLE_LIMIT, ServoStepperLogic.sanitizeAngle(1e9), 1e-9);
        assertEquals(-ServoStepperLogic.MAX_ANGLE_LIMIT, ServoStepperLogic.sanitizeAngle(-1e9), 1e-9);

        assertEquals(32.0, ServoStepperLogic.sanitizeMaxRpm(0.0, 32.0), 1e-9);
        assertEquals(32.0, ServoStepperLogic.sanitizeMaxRpm(Double.NaN, 32.0), 1e-9);
        assertEquals(ServoStepperLogic.MIN_MAX_RPM, ServoStepperLogic.sanitizeMaxRpm(0.2, 32.0), 1e-9);
        assertEquals(SpeedRegulatorLogic.MAX_RPM, ServoStepperLogic.sanitizeMaxRpm(999.0, 64.0), 1e-9);

        assertEquals(0.0, ServoStepperLogic.sanitizeMaxSu(-10.0), 1e-9);
        assertEquals(0.0, ServoStepperLogic.sanitizeMaxSu(Double.POSITIVE_INFINITY), 1e-9);
        assertEquals(512.0, ServoStepperLogic.sanitizeMaxSu(512.0), 1e-9);

        // Unlimited SU only slips when network itself is overstressed
        assertFalse(ServoStepperLogic.shouldClutchSlip(0.0, 9999.0f, false));
        assertTrue(ServoStepperLogic.shouldClutchSlip(0.0, 10.0f, true));

        // Finite MaxSU slips above limit or when overstressed
        assertFalse(ServoStepperLogic.shouldClutchSlip(256.0, 256.0f, false));
        assertTrue(ServoStepperLogic.shouldClutchSlip(256.0, 257.0f, false));
        assertTrue(ServoStepperLogic.shouldClutchSlip(256.0, 100.0f, true));
    }

    @Test
    void multiTickApproachConvergesWithoutOvershoot() {
        // Positive trajectory: 0 -> 90 deg at max 32 RPM
        double angle = 0.0;
        double rpm = 0.0;
        boolean arrived = false;
        for (int t = 0; t < 60; t++) {
            AngleStepResult res = ServoStepperLogic.computeStep(
                    angle, 90.0, 32.0, ServoStepperLogic.STEPPER_DEADBAND_DEG, true, true, false, rpm);
            angle = res.nextAngleDeg();
            rpm = res.commandRpm();
            if (res.atTarget()) {
                assertEquals(90.0, angle, 1e-9);
                assertEquals(0.0, rpm, 1e-9);
                assertFalse(res.moving());
                arrived = true;
                break;
            }
            assertTrue(res.moving());
            assertTrue(rpm > 0.0 && rpm <= 32.0);
        }
        assertTrue(arrived, "Stepper should converge to 90 degrees within 60 ticks");

        // Negative trajectory: 0 -> -45 deg at precision servo 0.1 deg deadband
        angle = 0.0;
        rpm = 0.0;
        arrived = false;
        for (int t = 0; t < 60; t++) {
            AngleStepResult res = ServoStepperLogic.computeStep(
                    angle, -45.0, 64.0, ServoStepperLogic.SERVO_DEADBAND_DEG, true, true, false, rpm);
            angle = res.nextAngleDeg();
            rpm = res.commandRpm();
            if (res.atTarget()) {
                assertEquals(-45.0, angle, 1e-9);
                assertEquals(0.0, rpm, 1e-9);
                assertFalse(res.moving());
                arrived = true;
                break;
            }
            assertTrue(rpm < 0.0 && rpm >= -64.0);
        }
        assertTrue(arrived, "Precision Servo should converge to -45 degrees within 60 ticks");
    }

    @Test
    void disabledAndClutchSlippingStopCommandRpm() {
        AngleStepResult disabled = ServoStepperLogic.computeStep(
                10.0, 90.0, 32.0, 0.5, false, true, false, 16.0);
        assertEquals(0.0, disabled.commandRpm(), 1e-9);
        assertFalse(disabled.moving());
        assertFalse(disabled.slipping());

        AngleStepResult slip = ServoStepperLogic.computeStep(
                10.0, 90.0, 64.0, 0.1, true, true, true, 32.0);
        assertEquals(0.0, slip.commandRpm(), 1e-9);
        assertFalse(slip.moving());
        assertTrue(slip.slipping());
        assertEquals(10.0, slip.nextAngleDeg(), 1e-9);
    }

    @Test
    void stepperAndServoAssetsExistAndTexturesAreHiRes() throws IOException {
        Path bsDir = Path.of("src/main/resources/assets/create_brasswire/blockstates");
        Path blockDir = Path.of("src/main/resources/assets/create_brasswire/models/block");
        Path itemDir = Path.of("src/main/resources/assets/create_brasswire/models/item");
        for (String id : List.of("wired_stepper", "precision_servo")) {
            assertTrue(Files.isRegularFile(bsDir.resolve(id + ".json")), "Missing blockstate: " + id);
            assertTrue(Files.isRegularFile(blockDir.resolve(id + ".json")), "Missing model: " + id);
            assertTrue(Files.isRegularFile(blockDir.resolve(id + "_active.json")), "Missing active model: " + id);
            assertTrue(Files.isRegularFile(itemDir.resolve(id + ".json")), "Missing item model: " + id);
        }

        Path texDir = Path.of("src/main/resources/assets/create_brasswire/textures/block/kinetic");
        for (String name : List.of(
                "stepper_casing.png", "stepper_casing_active.png", "stepper_end.png",
                "precision_servo_casing.png", "precision_servo_casing_active.png", "precision_servo_end.png")) {
            Path p = texDir.resolve(name);
            assertTrue(Files.isRegularFile(p), "Missing texture: " + p);
            BufferedImage img = ImageIO.read(p.toFile());
            assertNotNull(img, "Unreadable texture: " + p);
            assertTrue(img.getWidth() >= 32 && img.getHeight() >= 32,
                    "Expected >= 32x32 texture for " + name + ", got " + img.getWidth() + "x" + img.getHeight());
        }
    }
}
