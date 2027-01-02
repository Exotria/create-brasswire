package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.punchcard.PunchcardData.CorruptionMode;
import com.exotria.createbrasswire.core.punchcard.PunchcardLogic;
import com.exotria.createbrasswire.core.punchcard.PunchcardLogic.CorruptedSample;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class PunchcardSystemTest {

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
                if (v != null) return v;
                for (var p : op.ports()) {
                    if (p.id().equals(id)) return p.defaultValue();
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
    void immutableRomValidationAndMixedTypedValuesWork() {
        List<WireValue> mixed = List.of(
                PunchcardLogic.parseTypedInput("number", "42.5"),
                PunchcardLogic.parseTypedInput("string", "OUTPOST_NORTH"),
                PunchcardLogic.parseTypedInput("vec3", "10, 64, -20"),
                PunchcardLogic.parseTypedInput("item_filter", "minecraft:iron_ingot")
        );
        assertTrue(PunchcardLogic.validateStamp(PunchcardData.BLANK, mixed, 8));
        assertFalse(PunchcardLogic.validateStamp(PunchcardData.BLANK, List.of(), 8));
        assertFalse(PunchcardLogic.validateStamp(PunchcardData.BLANK, mixed, 2));

        PunchcardData card = PunchcardData.punched("Survey Alpha", 0x06B6D4, mixed);
        assertTrue(card.isPunched());
        assertTrue(card.isStampedRom());
        assertEquals(4, card.slotCount());
        assertEquals(42.5, card.valueAt(0).asNumber(), 1e-6);
        assertEquals("OUTPOST_NORTH", card.valueAt(1).asString());
        assertEquals(new Vec3d(10, 64, -20), card.valueAt(2).asVector());
        assertEquals(MatchSpec.parse("minecraft:iron_ingot"), card.valueAt(3).asItemFilter());

        // Cannot overwrite an already-stamped ROM card
        assertFalse(PunchcardLogic.validateStamp(card, mixed, 8));

        // Deterministic hole-pattern glyph strip
        int h1 = card.holePatternHash();
        assertNotEquals(0, h1);
        assertEquals(h1, card.holePatternHash());
        assertEquals(9, PunchcardLogic.formatHolePatternAscii(h1).length()); // "xxxx xxxx"

        // Wiping preserves stripe color only
        PunchcardData wiped = card.wipedToBlank();
        assertTrue(wiped.isBlank());
        assertEquals(0x06B6D4, wiped.stripeColorRgb());
        assertEquals(0, wiped.slotCount());
    }

    @Test
    void corruptedCardsDecodeCleanlyThroughArithmeticGates() {
        PunchcardData offsetCard = PunchcardData.corrupted("Vault Bearing", 0xEF4444, 137.25, CorruptionMode.OFFSET, 1.3);
        PunchcardData scaleCard = PunchcardData.corrupted("Carrier Freq", 0xEF4444, 440.0, CorruptionMode.SCALE, 0.7);

        for (long t : new long[]{0L, 17L, 53L, 120L, 512L}) {
            CorruptedSample os = PunchcardLogic.sampleCorrupted(offsetCard, t);
            Map<String, WireValue> sub = evalGate("subtract", t, Map.of(
                    "A", WireValue.ofNumber(os.rawSignal()),
                    "B", WireValue.ofNumber(os.driftKey())
            ));
            assertEquals(137.25, sub.get("Out").asNumber(), 1e-4, "OFFSET decode mismatch at tick " + t);

            CorruptedSample ss = PunchcardLogic.sampleCorrupted(scaleCard, t);
            Map<String, WireValue> div = evalGate("divide", t, Map.of(
                    "A", WireValue.ofNumber(ss.rawSignal()),
                    "B", WireValue.ofNumber(ss.multiplier())
            ));
            assertEquals(440.0, div.get("Out").asNumber(), 1e-4, "SCALE decode mismatch at tick " + t);
        }
    }

    @Test
    void highDensityMacroCardStepIndexingAndAutoAdvanceWork() {
        List<WireValue> values = new ArrayList<>();
        for (int s = 0; s < 3; s++) {
            for (int c = 0; c < 4; c++) {
                values.add(WireValue.ofNumber(s * 100 + c));
            }
        }
        PunchcardData macro = PunchcardData.macro("Perimeter Seq", 0x8B5CF6, values, 4, 20);
        assertEquals(3, macro.stepCount());
        assertEquals(0.0, macro.stepValueAt(0, 0).asNumber(), 1e-6);
        assertEquals(102.0, macro.stepValueAt(1, 2).asNumber(), 1e-6);
        assertEquals(203.0, macro.stepValueAt(2, 3).asNumber(), 1e-6);
        // Wraps modulo stepCount
        assertEquals(3.0, macro.stepValueAt(3, 3).asNumber(), 1e-6);

        assertEquals(1, PunchcardLogic.computeNextMacroStep(0, 3, true, false, 20, 0));
        assertEquals(0, PunchcardLogic.computeNextMacroStep(2, 3, true, false, 20, 0));
        assertEquals(1, PunchcardLogic.computeNextMacroStep(1, 3, false, true, 20, 10));
        assertEquals(2, PunchcardLogic.computeNextMacroStep(1, 3, false, true, 20, 20));
        assertEquals(1, PunchcardLogic.computeNextMacroStep(1, 3, false, false, 20, 100));
    }

    @Test
    void cardDeckModelsBoundsAndTexturesAreValid() throws IOException {
        Path modelPath = Path.of("src/main/resources/assets/create_brasswire/models/block/brass_card_deck.json");
        assertTrue(Files.isRegularFile(modelPath));
        String json = Files.readString(modelPath);
        Matcher m = BOX_PATTERN.matcher(json);
        int count = 0;
        while (m.find()) {
            count++;
            for (int g = 1; g <= 6; g++) {
                double coord = Double.parseDouble(m.group(g));
                assertTrue(coord >= 0.0 && coord <= 16.0, "Out of [0..16] bounds in brass_card_deck.json: " + coord);
            }
        }
        assertTrue(count >= 2);

        for (String rel : List.of(
                "item/brass_punchcard.png",
                "item/brass_punchcard_stripe.png",
                "item/high_density_punchcard.png",
                "item/high_density_punchcard_stripe.png",
                "block/punchcard/card_deck_side.png",
                "block/punchcard/card_deck_front.png",
                "block/punchcard/card_deck_top_empty.png",
                "block/punchcard/card_deck_top_blank.png",
                "block/punchcard/card_deck_top_punched.png",
                "block/punchcard/card_deck_top_corrupted.png",
                "block/punchcard/card_deck_top_macro.png"
        )) {
            Path p = Path.of("src/main/resources/assets/create_brasswire/textures/" + rel);
            assertTrue(Files.isRegularFile(p), "Missing texture: " + p);
            BufferedImage img = ImageIO.read(p.toFile());
            assertNotNull(img);
            assertTrue(img.getWidth() >= 32 && img.getHeight() >= 32, "Expected >= 32x32 for " + rel);
        }
    }
}
