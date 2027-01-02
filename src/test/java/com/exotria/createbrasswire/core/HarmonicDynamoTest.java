package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.PidControllerMath;
import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic;
import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic.DynamoStepInput;
import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic.DynamoStepResult;
import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic.VisualTier;
import com.exotria.createbrasswire.core.kinetic.SpeedRegulatorLogic;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class HarmonicDynamoTest {

    private static final Pattern BOX_PATTERN = Pattern.compile(
            "\"from\"\\s*:\\s*\\[\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*\\]\\s*,\\s*"
                    + "\"to\"\\s*:\\s*\\[\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*\\]"
    );

    @Test
    void narrowResonanceCurveAndLoadDriftBehaveAsDesigned() {
        assertEquals(64.0, HarmonicDynamoLogic.computeTargetRpm(0.0), 1e-6);
        assertEquals(88.0, HarmonicDynamoLogic.computeTargetRpm(1.0), 1e-6);
        assertEquals(224.0, HarmonicDynamoLogic.computeTargetRpm(20.0), 1e-6);
        assertEquals(64.0, HarmonicDynamoLogic.computeTargetRpm(Double.NaN), 1e-6);
        assertEquals(64.0, HarmonicDynamoLogic.computeTargetRpm(-5.0), 1e-6);

        // Steady-state at sweet spot = full strength, zero noise
        DynamoStepResult peak = HarmonicDynamoLogic.step(new DynamoStepInput(64.0, 0, 64.0, false, 0.0));
        assertEquals(1.0, peak.fieldStrength(), 1e-6);
        assertEquals(0.0, peak.fieldNoise(), 1e-6);
        assertEquals(0.0, peak.targetDelta(), 1e-6);
        assertTrue(peak.withinPureBand());
        assertEquals(VisualTier.ACTIVE, peak.visualTier());

        // Starved RPM drops field sharply
        DynamoStepResult starved = HarmonicDynamoLogic.step(new DynamoStepInput(32.0, 0, 32.0, false, 0.0));
        assertTrue(starved.fieldStrength() < 0.05, "Expected weak field when starved, got " + starved.fieldStrength());
        assertTrue(starved.targetDelta() < 0.0);
        assertFalse(starved.withinPureBand());
        assertTrue(starved.needleNormalized() < -0.9);

        // Oversaturated RPM lowers field and injects significant harmonic noise
        DynamoStepResult over = HarmonicDynamoLogic.step(new DynamoStepInput(100.0, 0, 100.0, false, 0.0));
        assertTrue(over.fieldStrength() < 0.05, "Expected weak field when oversaturated, got " + over.fieldStrength());
        assertTrue(over.fieldNoise() > 0.7, "Expected high noise when oversaturated, got " + over.fieldNoise());
        assertTrue(over.targetDelta() > 0.0);
        assertEquals(VisualTier.NOISY, over.visualTier());
        assertTrue(over.needleNormalized() > 0.9);

        // Stopped / overstressed settles to OFF and drops pure counter
        DynamoStepResult overstressed = HarmonicDynamoLogic.step(new DynamoStepInput(64.0, 50, 64.0, true, 0.0));
        assertEquals(0, overstressed.pureCycleTicks());
        assertFalse(overstressed.pureField());
        assertEquals(VisualTier.NOISY, overstressed.visualTier());
    }

    @Test
    void magneticHysteresisAndSlewNoiseRewardSmoothRamping() {
        // Sudden jump from 0 to 64 RPM lags behind and triggers eddy slew noise
        DynamoStepResult jump = HarmonicDynamoLogic.step(new DynamoStepInput(0.0, 0, 64.0, false, 0.0));
        assertTrue(jump.fluxRpm() > 0.0 && jump.fluxRpm() < 15.0,
                "Expected magnetic inertia lag on step up, got " + jump.fluxRpm());
        assertTrue(jump.fieldNoise() > 0.25,
                "Expected slew-rate eddy noise on sharp RPM step, got " + jump.fieldNoise());

        // Smooth decay from 64 to 0 falls slightly faster than rise (0.15 vs 0.11)
        DynamoStepResult decay = HarmonicDynamoLogic.step(new DynamoStepInput(64.0, 0, 0.0, false, 0.0));
        double riseFrac = jump.fluxRpm() / 64.0;
        double fallFrac = (64.0 - decay.fluxRpm()) / 64.0;
        assertTrue(fallFrac > riseFrac, "Expected decay alpha > rise alpha");

        // Small steady ramp produces minimal slew noise
        DynamoStepResult smooth = HarmonicDynamoLogic.step(new DynamoStepInput(63.5, 0, 64.0, false, 0.0));
        assertTrue(smooth.fieldNoise() < 0.05, "Expected low noise on gentle ramp, got " + smooth.fieldNoise());
    }

    @Test
    void pureFieldHoldCycleCapacitorChargingAndYieldMultiplier() {
        int hold = 0;
        DynamoStepResult last = null;
        for (int t = 0; t < HarmonicDynamoLogic.PURE_FIELD_HOLD_TICKS - 1; t++) {
            last = HarmonicDynamoLogic.step(new DynamoStepInput(64.0, hold, 64.0, false, 0.0));
            hold = last.pureCycleTicks();
            assertFalse(last.pureField(), "Should not lock before full 60-tick cycle (tick " + t + ")");
        }
        last = HarmonicDynamoLogic.step(new DynamoStepInput(64.0, hold, 64.0, false, 0.0));
        assertTrue(last.pureField(), "Should lock Pure Field on tick 60");
        assertEquals(VisualTier.PURE, last.visualTier());
        assertEquals(1.5, HarmonicDynamoLogic.yieldMultiplier(last.pureField()), 1e-6);
        assertEquals(1.0, HarmonicDynamoLogic.yieldMultiplier(false), 1e-6);

        // Dropping outside ±2% decays counter by 2 ticks/tick and immediately clears pureField
        DynamoStepResult drift = HarmonicDynamoLogic.step(new DynamoStepInput(70.0, last.pureCycleTicks(), 70.0, false, 0.0));
        assertFalse(drift.pureField());
        assertEquals(HarmonicDynamoLogic.PURE_FIELD_HOLD_TICKS - 2, drift.pureCycleTicks());

        // Capacitor charges only while pureField == true
        assertEquals(0, HarmonicDynamoLogic.stepCapacitorCharge(0, false));
        assertEquals(10, HarmonicDynamoLogic.stepCapacitorCharge(0, true));
        assertEquals(1000, HarmonicDynamoLogic.stepCapacitorCharge(995, true));
    }

    @Test
    void closedLoopPidAndSpeedRegulatorConvergeAndRelockAcrossLoadStep() {
        GateState pidState = new GateState();
        double fluxRpm = 0.0;
        int pureTicks = 0;
        double appliedRegRpm = 0.0;
        long lastCommitTick = Long.MIN_VALUE;
        boolean lockedBeforeLoad = false;
        boolean lockedAfterLoad = false;
        double prevTargetDelta = -64.0;

        for (long tick = 0; tick < 700; tick++) {
            double load = tick < 350 ? 0.0 : 1.0; // Step load shifts target from 64 -> 88 RPM!
            double desiredRegRpm = SpeedRegulatorLogic.sanitizeTargetRpm(appliedRegRpm, true);

            // Feed TargetDelta into Brasswire's PID (Setpoint = 0, Process = TargetDelta)
            Map<String, WireValue> in = new HashMap<>();
            in.put("Setpoint", WireValue.ofNumber(0.0));
            in.put("Process", WireValue.ofNumber(prevTargetDelta));
            in.put("Kp", WireValue.ofNumber(1.2));
            in.put("Ki", WireValue.ofNumber(0.8));
            in.put("Kd", WireValue.ofNumber(0.15));
            in.put("OutMin", WireValue.ofNumber(0.0));
            in.put("OutMax", WireValue.ofNumber(256.0));
            in.put("Deadband", WireValue.ofNumber(0.0));
            in.put("IntegralMax", WireValue.ofNumber(600.0));
            in.put("Reset", WireValue.ofBoolean(false));
            in.put("AutoTune", WireValue.ofBoolean(false));
            final long currentTick = tick;
            com.exotria.createbrasswire.core.port.WireEvaluationContext wireCtx =
                    new com.exotria.createbrasswire.core.port.WireEvaluationContext() {
                        @Override public long currentTick() { return currentTick; }
                        @Override public WireValue getInput(String portId) { return in.getOrDefault(portId, WireValue.ZERO); }
                        @Override public boolean isConnected(String portId) { return in.containsKey(portId); }
                        @Override public boolean isSourceUnloaded(String portId) { return false; }
                        @Override public void requestNextTick() {}
                    };
            Map<String, WireValue> out = new HashMap<>();
            GateEvalContext ctx = new GateEvalContext(wireCtx, pidState, out, 200, 1024);
            PidControllerMath.evaluate(ctx);

            desiredRegRpm = SpeedRegulatorLogic.sanitizeTargetRpm(out.get("Out").asNumber(), true);
            if (SpeedRegulatorLogic.shouldCommitUpdate(appliedRegRpm, desiredRegRpm, lastCommitTick, tick)) {
                appliedRegRpm = desiredRegRpm;
                lastCommitTick = tick;
            }

            DynamoStepResult step = HarmonicDynamoLogic.step(new DynamoStepInput(
                    fluxRpm, pureTicks, appliedRegRpm, false, load
            ));
            fluxRpm = step.fluxRpm();
            pureTicks = step.pureCycleTicks();
            prevTargetDelta = step.targetDelta();

            if (tick < 350 && step.pureField()) {
                lockedBeforeLoad = true;
            }
            if (tick >= 350 && step.pureField()) {
                lockedAfterLoad = true;
            }
        }

        assertTrue(lockedBeforeLoad, "Closed-loop PID + Speed Regulator must lock Pure Field at load 0.0 (64 RPM)");
        assertTrue(lockedAfterLoad, "Closed-loop PID + Speed Regulator must re-lock Pure Field after load step to 1.0 (88 RPM)");
    }

    @Test
    void modelBoundsAreWithinCubeAndTexturesAreHiRes() throws IOException {
        for (String modelName : List.of("harmonic_dynamo.json", "harmonic_dynamo_rotor.json")) {
            Path modelPath = Path.of("src/main/resources/assets/create_brasswire/models/block/" + modelName);
            assertTrue(Files.isRegularFile(modelPath), "Missing model: " + modelPath);
            String json = Files.readString(modelPath);
            Matcher m = BOX_PATTERN.matcher(json);
            int count = 0;
            while (m.find()) {
                count++;
                for (int g = 1; g <= 6; g++) {
                    double coord = Double.parseDouble(m.group(g));
                    assertTrue(coord >= 0.0 && coord <= 16.0,
                            "Element coordinate out of [0..16] bounds in " + modelName + ": " + coord);
                }
            }
            assertTrue(count >= 3, "Expected >= 3 elements in " + modelName + ", found " + count);
        }

        Path kinDir = Path.of("src/main/resources/assets/create_brasswire/textures/block/kinetic");
        for (String name : List.of(
                "harmonic_dynamo_front_off.png",
                "harmonic_dynamo_front_active.png",
                "harmonic_dynamo_front_pure.png",
                "harmonic_dynamo_front_noisy.png",
                "harmonic_dynamo_side.png",
                "harmonic_dynamo_top.png",
                "harmonic_dynamo_back.png",
                "harmonic_dynamo_coil.png",
                "harmonic_dynamo_coil_glow.png"
        )) {
            Path p = kinDir.resolve(name);
            assertTrue(Files.isRegularFile(p), "Missing texture: " + p);
            BufferedImage img = ImageIO.read(p.toFile());
            assertNotNull(img, "Unreadable texture: " + p);
            assertTrue(img.getWidth() >= 32 && img.getHeight() >= 32,
                    "Expected >= 32x32 texture for " + name + ", got " + img.getWidth() + "x" + img.getHeight());
        }

        Path capTex = Path.of("src/main/resources/assets/create_brasswire/textures/item/resonant_capacitor.png");
        assertTrue(Files.isRegularFile(capTex), "Missing texture: " + capTex);
        BufferedImage capImg = ImageIO.read(capTex.toFile());
        assertNotNull(capImg);
        assertTrue(capImg.getWidth() >= 32 && capImg.getHeight() >= 32);
    }

    @Test
    void electromagnetModeAttractionRepulsionNoiseJitterAndSafetyClamp() {
        var dynamoPos = new com.exotria.createbrasswire.core.value.Vec3d(0, 64, 0);
        var targetPos = new com.exotria.createbrasswire.core.value.Vec3d(4, 64, 0);

        // Polarity 0 -> zero force
        assertEquals(com.exotria.createbrasswire.core.value.Vec3d.ZERO,
                HarmonicDynamoLogic.computeElectromagnetImpulse(dynamoPos, targetPos, 0.0, 1.0, 0.0, 8.0, 0.65, 10));

        // Polarity +1 attracts (-X toward dynamo), Polarity -1 repels (+X away from dynamo)
        var pull = HarmonicDynamoLogic.computeElectromagnetImpulse(dynamoPos, targetPos, 1.0, 1.0, 0.0, 8.0, 0.65, 10);
        var push = HarmonicDynamoLogic.computeElectromagnetImpulse(dynamoPos, targetPos, -1.0, 1.0, 0.0, 8.0, 0.65, 10);
        assertTrue(pull.x() < -0.04, "Expected negative X pull toward dynamo, got " + pull.x());
        assertTrue(push.x() > 0.04, "Expected positive X push away from dynamo, got " + push.x());
        assertEquals(0.0, pull.z(), 1e-9, "PureField (noise=0) should have zero transverse jitter");

        // Noisy field injects lateral shudder/jitter
        var noisy = HarmonicDynamoLogic.computeElectromagnetImpulse(dynamoPos, targetPos, 1.0, 1.0, 0.8, 8.0, 0.65, 10);
        assertTrue(Math.abs(noisy.z()) > 1e-4 || Math.abs(noisy.y()) > 1e-4, "FieldNoise > 0 should inject transverse jitter");

        // Hard safety clamp bounds output magnitude strictly <= maxVelocityPerTick
        var clamped = HarmonicDynamoLogic.computeElectromagnetImpulse(dynamoPos, targetPos, 1.0, 1.0, 0.9, 8.0, 0.02, 10);
        double mag = Math.sqrt(clamped.x() * clamped.x() + clamped.y() * clamped.y() + clamped.z() * clamped.z());
        assertTrue(mag <= 0.02 + 1e-6);
    }
}
