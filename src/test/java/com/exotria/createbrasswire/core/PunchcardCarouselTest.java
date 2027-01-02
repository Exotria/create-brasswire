package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardCarouselLogic;
import com.exotria.createbrasswire.core.punchcard.PunchcardCarouselLogic.IndexStepInput;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class PunchcardCarouselTest {

    private static final Pattern BOX_PATTERN = Pattern.compile(
            "\"from\"\\s*:\\s*\\[\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*\\]\\s*,\\s*"
                    + "\"to\"\\s*:\\s*\\[\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*,\\s*([\\d.-]+)\\s*\\]"
    );

    @Test
    void indexClampingNameLookupAndSkipEmptyWraparoundWork() {
        boolean[] occ = new boolean[16];
        String[] names = new String[16];
        occ[0] = true; names[0] = "CREEPER_BAND";
        occ[2] = true; names[2] = "PHANTOM_BAND";
        occ[5] = true; names[5] = "NORTH_OUTPOST";
        occ[14] = true; names[14] = "SOUTH_BASE";

        // SelectIndex clamping
        assertEquals(0, PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                2, true, -9.0, false, "", false, false, true, occ, names)));
        assertEquals(15, PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                2, true, 99.0, false, "", false, false, true, occ, names)));

        // SelectName exact + prefix (case-insensitive)
        assertEquals(5, PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                0, false, 0, true, "north_outpost", false, false, true, occ, names)));
        assertEquals(5, PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                0, false, 0, true, "NORTH", false, false, true, occ, names)));
        // Unmatched name holds current index
        assertEquals(2, PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                2, false, 0, true, "DOES_NOT_EXIST", false, false, true, occ, names)));

        // Next/Prev with skipEmpty = true
        assertEquals(2, PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                0, false, 0, false, "", true, false, true, occ, names)));
        assertEquals(0, PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                14, false, 0, false, "", true, false, true, occ, names)));
        assertEquals(14, PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                0, false, 0, false, "", false, true, true, occ, names)));

        // Next with skipEmpty = false moves linearly
        assertEquals(1, PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                0, false, 0, false, "", true, false, false, occ, names)));
    }

    @Test
    void drumInterpolationTakesShortestArcAcrossZeroSeam() {
        assertEquals(337.5, PunchcardCarouselLogic.drumTargetAngleDeg(15), 1e-6);
        assertEquals(0.0, PunchcardCarouselLogic.drumTargetAngleDeg(0), 1e-6);

        // From slot 15 (337.5°) to slot 0 (0.0°) steps forward across 360° (+9° -> 346.5°)
        assertEquals(346.5, PunchcardCarouselLogic.stepDrumAngleDeg(337.5, 0.0, 9.0), 1e-6);
        // From slot 0 (0.0°) to slot 15 (337.5°) steps backward across 0° (-9° -> 351.0°)
        assertEquals(351.0, PunchcardCarouselLogic.stepDrumAngleDeg(0.0, 337.5, 9.0), 1e-6);
        // Snaps cleanly when remaining arc <= maxStep
        assertEquals(0.0, PunchcardCarouselLogic.stepDrumAngleDeg(355.0, 0.0, 9.0), 1e-6);
    }

    @Test
    void timerOscillatorCyclesThreeCardPerimeterBankAndSpeedDialWorks() {
        boolean[] occ = new boolean[16];
        String[] names = new String[16];
        PunchcardData[] bank = new PunchcardData[16];
        occ[0] = true; names[0] = "BAND_A"; bank[0] = PunchcardData.punched("BAND_A", 0x06B6D4, List.of(WireValue.ofNumber(180)));
        occ[4] = true; names[4] = "BAND_B"; bank[4] = PunchcardData.punched("BAND_B", 0x10B981, List.of(WireValue.ofNumber(320)));
        occ[11] = true; names[11] = "BAND_C"; bank[11] = PunchcardData.punched("BAND_C", 0x8B5CF6, List.of(WireValue.ofNumber(510)));

        // Emergent synergy 1: Timer oscillator driving Next across sparse 16-slot drum
        WireGateOp timer = GateRegistry.get("timer_oscillator");
        assertNotNull(timer);
        GateState st = new GateState();
        boolean prevHigh = false;
        int active = 0;
        StringBuilder visited = new StringBuilder();
        visited.append(active);
        for (long t = 0; t < 40; t++) {
            final long tick = t;
            java.util.Map<String, WireValue> out = new java.util.HashMap<>();
            Map<String, WireValue> in = Map.of(
                    "Run", WireValue.ONE,
                    "PeriodTicks", WireValue.ofNumber(10.0),
                    "DutyCycle", WireValue.ofNumber(0.5)
            );
            timer.evaluate(new GateEvalContext(new WireEvaluationContext() {
                @Override public long currentTick() { return tick; }
                @Override public WireValue getInput(String id) { return in.getOrDefault(id, WireValue.ZERO); }
                @Override public boolean isConnected(String id) { return in.containsKey(id); }
                @Override public boolean isSourceUnloaded(String id) { return false; }
                @Override public void requestNextTick() {}
            }, st, out, 200, 1024));
            boolean high = out.getOrDefault("Out", WireValue.ZERO).asBoolean();
            boolean rising = high && !prevHigh;
            prevHigh = high;
            if (rising) {
                active = PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                        active, false, 0, false, "", true, false, true, occ, names));
                visited.append(",").append(active);
            }
        }
        assertTrue(visited.toString().contains("0,4,11,0") || visited.toString().contains("4,11,0"),
                "Expected Timer->Next cyclic perimeter sequence 0->4->11->0, got: " + visited);

        // Emergent synergy 2: Mechanical outpost speed-dial via SelectName
        occ[7] = true;
        names[7] = "NORTH_RELAY";
        bank[7] = PunchcardData.punched("NORTH_RELAY", 0xEF4444, List.of(
                WireValue.ofString("NET_NORTH_ALPHA"),
                WireValue.ofVector(new Vec3d(240, 88, -610))
        ));
        int dialed = PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                0, false, 0, true, "NORTH", false, false, true, occ, names));
        assertEquals(7, dialed);
        assertEquals("NET_NORTH_ALPHA", bank[dialed].valueAt(0).asString());
        assertEquals(new Vec3d(240, 88, -610), bank[dialed].valueAt(1).asVector());
    }

    @Test
    void carouselModelsBoundsAndTexturesAreValid() throws IOException {
        for (String modelName : List.of("brass_punchcard_carousel.json", "punchcard_carousel_drum.json")) {
            Path p = Path.of("src/main/resources/assets/create_brasswire/models/block/" + modelName);
            assertTrue(Files.isRegularFile(p), "Missing model: " + p);
            String json = Files.readString(p);
            Matcher m = BOX_PATTERN.matcher(json);
            int count = 0;
            while (m.find()) {
                count++;
                for (int g = 1; g <= 6; g++) {
                    double coord = Double.parseDouble(m.group(g));
                    assertTrue(coord >= 0.0 && coord <= 16.0, "Out of [0..16] bounds in " + modelName + ": " + coord);
                }
            }
            assertTrue(count >= 2);
        }

        for (String name : List.of(
                "carousel_base.png",
                "carousel_side.png",
                "carousel_top.png",
                "carousel_readhead.png",
                "carousel_drum.png"
        )) {
            Path p = Path.of("src/main/resources/assets/create_brasswire/textures/block/punchcard/" + name);
            assertTrue(Files.isRegularFile(p), "Missing texture: " + p);
            BufferedImage img = ImageIO.read(p.toFile());
            assertNotNull(img);
            assertTrue(img.getWidth() >= 32 && img.getHeight() >= 32);
        }
    }
}
