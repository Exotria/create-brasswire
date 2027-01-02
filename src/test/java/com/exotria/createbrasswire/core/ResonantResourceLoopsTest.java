package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.kinetic.ResonantResourceLogic;
import com.exotria.createbrasswire.core.kinetic.ResonantResourceLogic.HarvestOutcome;
import com.exotria.createbrasswire.core.kinetic.ResonantResourceLogic.MillYieldResult;
import com.exotria.createbrasswire.core.kinetic.SpeedRegulatorLogic;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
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

class ResonantResourceLoopsTest {

    private static final Pattern BOX_PATTERN = Pattern.compile(
            "\"from\"\\s*:\\s*\\[\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*\\]\\s*,\\s*"
                    + "\"to\"\\s*:\\s*\\[\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*\\]"
    );

    private static Map<String, WireValue> evalGate(String gateId, long tick, Map<String, WireValue> inputs) {
        WireGateOp op = GateRegistry.get(gateId);
        assertNotNull(op, "Missing gate: " + gateId);
        GateState state = new GateState();
        Map<String, WireValue> out = new HashMap<>();
        WireEvaluationContext wireCtx = new WireEvaluationContext() {
            @Override public long currentTick() { return tick; }
            @Override public WireValue getInput(String id) {
                WireValue v = inputs.get(id);
                if (v != null) {
                    return v;
                }
                for (var p : op.ports()) {
                    if (p.id().equals(id)) {
                        return p.defaultValue();
                    }
                }
                return WireValue.ZERO;
            }
            @Override public boolean isConnected(String id) { return inputs.containsKey(id); }
            @Override public boolean isSourceUnloaded(String id) { return false; }
            @Override public void requestNextTick() {}
        };
        op.evaluate(new GateEvalContext(wireCtx, state, out, 200, 1024));
        return out;
    }

    @Test
    void windowAlignmentAndHarvestingRulesAreExact() {
        assertEquals(0L, ResonantResourceLogic.windowPhase(0L));
        assertTrue(ResonantResourceLogic.isWindowAligned(0L));
        assertTrue(ResonantResourceLogic.isWindowAligned(30L));
        assertTrue(ResonantResourceLogic.isWindowAligned(60L));
        assertFalse(ResonantResourceLogic.isWindowAligned(61L));
        assertFalse(ResonantResourceLogic.isWindowAligned(2399L));
        assertTrue(ResonantResourceLogic.isWindowAligned(2400L));
        assertTrue(ResonantResourceLogic.isWindowAligned(2460L));
        assertFalse(ResonantResourceLogic.isWindowAligned(2461L));

        assertEquals(HarvestOutcome.NONE, ResonantResourceLogic.evaluateWiredHarvest(false, true, 0L));
        assertEquals(HarvestOutcome.NONE, ResonantResourceLogic.evaluateWiredHarvest(true, false, 0L));
        assertEquals(HarvestOutcome.PRISTINE_SHARD, ResonantResourceLogic.evaluateWiredHarvest(true, true, 42L));
        assertEquals(HarvestOutcome.STANDARD_SHARD, ResonantResourceLogic.evaluateWiredHarvest(true, true, 120L));

        assertEquals(0, ResonantResourceLogic.manualBreakShardCount(2, 1));
        assertEquals(1, ResonantResourceLogic.manualBreakShardCount(3, 0));
        assertEquals(2, ResonantResourceLogic.manualBreakShardCount(3, 1));
    }

    @Test
    void chronometerModuloComparatorCircuitDrivesPristineHarvests() {
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate("brass_chronometer"));

        for (long t : new long[]{0L, 45L, 60L, 61L, 1200L, 2399L, 2400L, 2460L, 2461L}) {
            Map<String, WireValue> chrono = evalGate("brass_chronometer", t, Map.of("Run", WireValue.ofNumber(1.0)));
            Map<String, WireValue> mod = evalGate("modulo", t, Map.of(
                    "A", chrono.get("WorldTime"),
                    "B", WireValue.ofNumber(2400.0)
            ));
            Map<String, WireValue> cmp = evalGate("less_or_equal", t, Map.of(
                    "A", mod.get("Out"),
                    "B", WireValue.ofNumber(60.0)
            ));
            boolean trigger = cmp.get("Out").asBoolean();
            HarvestOutcome outcome = ResonantResourceLogic.evaluateWiredHarvest(true, trigger, t);

            boolean expectedWindow = (t % 2400L) <= 60L;
            assertEquals(expectedWindow, trigger, "Unexpected comparator output at tick " + t);
            assertEquals(expectedWindow ? HarvestOutcome.PRISTINE_SHARD : HarvestOutcome.NONE, outcome);
        }
    }

    @Test
    void oreResonanceFormulaAndYieldsMatchRoadmapSpec() {
        assertEquals(0.0, ResonantResourceLogic.computeTargetMillRpm(0.0), 1e-6);
        assertEquals(32.0, ResonantResourceLogic.computeTargetMillRpm(8.0), 1e-6);
        assertEquals(64.0, ResonantResourceLogic.computeTargetMillRpm(24.0), 1e-6);
        assertEquals(112.0, ResonantResourceLogic.computeTargetMillRpm(48.0), 1e-6);
        assertEquals(128.0, ResonantResourceLogic.computeTargetMillRpm(56.0), 1e-6);

        assertTrue(ResonantResourceLogic.isRpmMatched(64.0, 24.0));
        assertTrue(ResonantResourceLogic.isRpmMatched(60.0, 24.0));
        assertTrue(ResonantResourceLogic.isRpmMatched(68.0, 24.0));
        assertFalse(ResonantResourceLogic.isRpmMatched(69.0, 24.0));
        assertTrue(ResonantResourceLogic.isRpmMatched(-64.0, 24.0));

        // Rolled freq stays clean integer in [8, 56]
        assertEquals(8.0f, ResonantResourceLogic.quantizeRolledFreq(0.0), 1e-6f);
        assertEquals(56.0f, ResonantResourceLogic.quantizeRolledFreq(1.0), 1e-6f);
        assertEquals(32.0f, ResonantResourceLogic.quantizeRolledFreq(0.5), 1e-6f);

        // Untuned yield
        MillYieldResult untuned = ResonantResourceLogic.computeMillYield(20, 60, 0.01);
        assertFalse(untuned.tuned());
        assertEquals(1, untuned.dustCount());
        assertFalse(untuned.intactCrystal());

        // Tuned yields (25% crystal chance)
        MillYieldResult tunedNoCrystal = ResonantResourceLogic.computeMillYield(36, 60, 0.50);
        assertTrue(tunedNoCrystal.tuned());
        assertEquals(3, tunedNoCrystal.dustCount());
        assertFalse(tunedNoCrystal.intactCrystal());

        MillYieldResult tunedCrystal = ResonantResourceLogic.computeMillYield(60, 60, 0.10);
        assertTrue(tunedCrystal.tuned());
        assertEquals(3, tunedCrystal.dustCount());
        assertTrue(tunedCrystal.intactCrystal());
    }

    @Test
    void endToEndOreFreqGateFormulaLocksSpeedRegulatorAcrossAllFrequencies() {
        for (double oreFreq : new double[]{8.0, 10.0, 24.0, 48.0, 56.0}) {
            Map<String, WireValue> mul = evalGate("multiply", 1L, Map.of(
                    "A", WireValue.ofNumber(oreFreq),
                    "B", WireValue.ofNumber(2.0)
            ));
            Map<String, WireValue> add = evalGate("add", 1L, Map.of(
                    "A", mul.get("Out"),
                    "B", WireValue.ofNumber(16.0)
            ));
            Map<String, WireValue> clamp = evalGate("clamp", 1L, Map.of(
                    "Value", add.get("Out"),
                    "Min", WireValue.ofNumber(32.0),
                    "Max", WireValue.ofNumber(128.0)
            ));
            double regRpm = SpeedRegulatorLogic.sanitizeTargetRpm(clamp.get("Out").asNumber(), true);
            assertTrue(ResonantResourceLogic.isRpmMatched(regRpm, oreFreq),
                    "2-gate formula failed to lock OreFreq=" + oreFreq + " (regRpm=" + regRpm + ")");
            MillYieldResult yield = ResonantResourceLogic.computeMillYield(60, 60, 0.9);
            assertEquals(3, yield.dustCount());
        }
    }

    @Test
    void modelsBoundsTexturesAndPristineShardDocsAreComplete() throws IOException {
        for (String modelName : List.of(
                "resonant_mill.json",
                "resonant_mill_cog.json",
                "resonant_crystal_cluster_0.json",
                "resonant_crystal_cluster_1.json",
                "resonant_crystal_cluster_2.json",
                "resonant_crystal_cluster_3.json",
                "resonant_crystal_cluster_aligned.json"
        )) {
            Path p = Path.of("src/main/resources/assets/create_brasswire/models/block/" + modelName);
            assertTrue(Files.isRegularFile(p), "Missing model: " + p);
            String json = Files.readString(p);
            Matcher m = BOX_PATTERN.matcher(json);
            int count = 0;
            while (m.find()) {
                count++;
                for (int g = 1; g <= 6; g++) {
                    double coord = Double.parseDouble(m.group(g));
                    assertTrue(coord >= 0.0 && coord <= 16.0,
                            "Coordinate out of [0..16] in " + modelName + ": " + coord);
                }
            }
            assertTrue(count >= 2, "Expected >= 2 elements in " + modelName);
        }

        for (String rel : List.of(
                "block/chip/gate_brass_chronometer.png",
                "block/kinetic/resonant_mill_side.png",
                "block/kinetic/resonant_mill_side_active.png",
                "block/kinetic/resonant_mill_side_matched.png",
                "block/kinetic/resonant_mill_top.png",
                "block/kinetic/resonant_mill_bottom.png",
                "block/kinetic/resonant_mill_cog.png",
                "block/resonant_crystal_0.png",
                "block/resonant_crystal_1.png",
                "block/resonant_crystal_2.png",
                "block/resonant_crystal_3.png",
                "block/resonant_crystal_aligned.png",
                "item/resonant_shard.png",
                "item/pristine_resonant_shard.png",
                "item/raw_resonant_ore.png",
                "item/resonant_dust.png"
        )) {
            Path p = Path.of("src/main/resources/assets/create_brasswire/textures/" + rel);
            assertTrue(Files.isRegularFile(p), "Missing texture: " + p);
            BufferedImage img = ImageIO.read(p.toFile());
            assertNotNull(img);
            assertTrue(img.getWidth() >= 32 && img.getHeight() >= 32, "Expected >= 32x32 for " + rel);
        }

        // Verify pristine_resonant_shard has full lang documentation too
        String lang = Files.readString(Path.of("src/main/resources/assets/create_brasswire/lang/en_us.json"));
        for (String suffix : List.of(".summary", ".usage", ".ports", ".tip")) {
            assertTrue(lang.contains("\"tooltip.create_brasswire.pristine_resonant_shard" + suffix + "\""),
                    "Missing pristine_resonant_shard lang key " + suffix);
        }
    }
}
