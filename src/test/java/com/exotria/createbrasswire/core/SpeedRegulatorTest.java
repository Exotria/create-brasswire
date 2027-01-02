package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.kinetic.SpeedRegulatorLogic;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeedRegulatorTest {

    private static final Pattern BOX_PATTERN = Pattern.compile(
            "\"from\"\\s*:\\s*\\[\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*\\]\\s*,\\s*"
                    + "\"to\"\\s*:\\s*\\[\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*\\]"
    );

    @Test
    void targetRpmSanitizationClampsQuantizesAndZeroesWhenDisabled() {
        assertEquals(0.0, SpeedRegulatorLogic.sanitizeTargetRpm(64.0, false), 1e-9);
        assertEquals(0.0, SpeedRegulatorLogic.sanitizeTargetRpm(Double.NaN, true), 1e-9);
        assertEquals(0.0, SpeedRegulatorLogic.sanitizeTargetRpm(Double.POSITIVE_INFINITY, true), 1e-9);
        assertEquals(0.0, SpeedRegulatorLogic.sanitizeTargetRpm(-0.2, true), 1e-9);
        assertEquals(256.0, SpeedRegulatorLogic.sanitizeTargetRpm(999.0, true), 1e-9);
        assertEquals(-256.0, SpeedRegulatorLogic.sanitizeTargetRpm(-999.0, true), 1e-9);
        assertEquals(64.0, SpeedRegulatorLogic.sanitizeTargetRpm(63.6, true), 1e-9);
        assertEquals(-32.0, SpeedRegulatorLogic.sanitizeTargetRpm(-32.4, true), 1e-9);
    }

    @Test
    void throttleCooldownAndInstantBypassWorkCorrectly() {
        // No-op when unchanged
        assertFalse(SpeedRegulatorLogic.shouldCommitUpdate(64.0, 64.0, 10L, 20L));

        // Smooth ramp throttles within 4-tick cooldown
        assertFalse(SpeedRegulatorLogic.shouldBypassThrottle(64.0, 72.0));
        assertFalse(SpeedRegulatorLogic.shouldCommitUpdate(64.0, 72.0, 10L, 11L));
        assertFalse(SpeedRegulatorLogic.shouldCommitUpdate(64.0, 72.0, 10L, 13L));
        assertTrue(SpeedRegulatorLogic.shouldCommitUpdate(64.0, 72.0, 10L, 14L));

        // Instant bypass on stop, start-from-zero, and direction reversal
        assertTrue(SpeedRegulatorLogic.shouldBypassThrottle(64.0, 0.0));
        assertTrue(SpeedRegulatorLogic.shouldCommitUpdate(64.0, 0.0, 10L, 10L));

        assertTrue(SpeedRegulatorLogic.shouldBypassThrottle(0.0, 32.0));
        assertTrue(SpeedRegulatorLogic.shouldCommitUpdate(0.0, 32.0, 10L, 10L));

        assertTrue(SpeedRegulatorLogic.shouldBypassThrottle(48.0, -48.0));
        assertTrue(SpeedRegulatorLogic.shouldCommitUpdate(48.0, -48.0, 10L, 11L));
        assertTrue(SpeedRegulatorLogic.shouldBypassThrottle(-16.0, 16.0));
    }

    @Test
    void rotationModifierOutputRpmAndStressRatioAreSafe() {
        assertEquals(0.0f, SpeedRegulatorLogic.computeRotationModifier(0.0f, 64.0), 1e-6f);
        assertEquals(0.0f, SpeedRegulatorLogic.computeRotationModifier(Float.NaN, 64.0), 1e-6f);
        assertEquals(0.0f, SpeedRegulatorLogic.computeRotationModifier(32.0f, 0.0), 1e-6f);
        assertEquals(2.0f, SpeedRegulatorLogic.computeRotationModifier(32.0f, 64.0), 1e-6f);
        assertEquals(-0.5f, SpeedRegulatorLogic.computeRotationModifier(64.0f, -32.0), 1e-6f);

        assertEquals(64.0, SpeedRegulatorLogic.computeActualOutputRpm(32.0f, false, 2.0f), 1e-6);
        assertEquals(0.0, SpeedRegulatorLogic.computeActualOutputRpm(32.0f, true, 2.0f), 1e-6);
        assertEquals(0.0, SpeedRegulatorLogic.computeActualOutputRpm(0.0f, false, 2.0f), 1e-6);
        assertEquals(0.0, SpeedRegulatorLogic.computeActualOutputRpm(32.0f, false, 0.0f), 1e-6);

        assertEquals(0.0, SpeedRegulatorLogic.computeStressRatio(0.0f, 0.0f), 1e-6);
        assertEquals(1.0, SpeedRegulatorLogic.computeStressRatio(64.0f, 0.0f), 1e-6);
        assertEquals(0.5, SpeedRegulatorLogic.computeStressRatio(256.0f, 512.0f), 1e-6);
        assertEquals(1.25, SpeedRegulatorLogic.computeStressRatio(640.0f, 512.0f), 1e-6);
        assertEquals(0.0, SpeedRegulatorLogic.computeStressRatio(Float.NaN, 512.0f), 1e-6);
    }

    @Test
    void modelBoundsAreWithinCubeAndTexturesAreHiRes() throws IOException {
        Path modelPath = Path.of("src/main/resources/assets/create_brasswire/models/block/wired_speed_regulator.json");
        assertTrue(Files.isRegularFile(modelPath), "Missing model: " + modelPath);
        String json = Files.readString(modelPath);
        Matcher m = BOX_PATTERN.matcher(json);
        int count = 0;
        while (m.find()) {
            count++;
            for (int g = 1; g <= 6; g++) {
                double coord = Double.parseDouble(m.group(g));
                assertTrue(coord >= 0.0 && coord <= 16.0,
                        "Element coordinate out of [0..16] bounds in wired_speed_regulator.json: " + coord);
            }
        }
        assertTrue(count >= 9, "Expected core + collars in wired_speed_regulator.json, found " + count);

        Path texDir = Path.of("src/main/resources/assets/create_brasswire/textures/block/kinetic");
        for (String name : List.of("speed_regulator_casing.png", "speed_regulator_casing_active.png", "speed_regulator_end.png")) {
            Path p = texDir.resolve(name);
            assertTrue(Files.isRegularFile(p), "Missing texture: " + p);
            BufferedImage img = ImageIO.read(p.toFile());
            assertNotNull(img, "Unreadable texture: " + p);
            assertTrue(img.getWidth() >= 32 && img.getHeight() >= 32,
                    "Expected >= 32x32 texture for " + name + ", got " + img.getWidth() + "x" + img.getHeight());
        }
    }
}
