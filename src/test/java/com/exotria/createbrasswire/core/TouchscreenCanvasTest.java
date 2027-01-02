package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoPage;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoWidget;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.ButtonAction;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.CanvasDocument;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.HitResult;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.MountFace;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.MountFacing;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PortBank;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.WidgetKind;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class TouchscreenCanvasTest {

    @Test
    void allFourPresetsAreOverlapFreeAndWithinBounds() {
        List<CanvasDocument> presets = List.of(
                BentoCanvasLayout.presetFourButtons(),
                BentoCanvasLayout.presetRadarAndControls(),
                BentoCanvasLayout.presetTelemetryConsole(),
                BentoCanvasLayout.presetCompanionTerminal(),
                BentoCanvasLayout.presetLedgerSheet()
        );
        for (CanvasDocument doc : presets) {
            assertEquals(BentoCanvasLayout.MAX_PAGES, doc.pages().size());
            for (BentoPage page : doc.pages()) {
                List<BentoWidget> ws = page.widgets();
                assertTrue(ws.size() <= BentoCanvasLayout.MAX_WIDGETS_PER_PAGE);
                for (int i = 0; i < ws.size(); i++) {
                    BentoWidget a = ws.get(i);
                    assertTrue(a.x() >= 0 && a.y() >= 0);
                    assertTrue(a.x() + a.w() <= BentoCanvasLayout.GRID_SIZE);
                    assertTrue(a.y() + a.h() <= BentoCanvasLayout.GRID_SIZE);
                    for (int j = i + 1; j < ws.size(); j++) {
                        assertFalse(a.overlaps(ws.get(j)),
                                "Preset " + doc.title() + " page " + page.index() + " has overlap: " + a + " vs " + ws.get(j));
                    }
                }
            }
        }
    }

    @Test
    void gridClampingOverlapRejectionAndMaxWidgetCapWork() {
        BentoWidget clamped = new BentoWidget(1, WidgetKind.BUTTON, 10, 10, 6, 6, "Big", 99, ButtonAction.MOMENTARY, 9, 5, 5, 0x1FFFFFF);
        assertEquals(10, clamped.x());
        assertEquals(2, clamped.w());
        assertEquals(2, clamped.h());
        assertEquals(BentoCanvasLayout.MAX_CHANNELS, clamped.channel());
        assertEquals(BentoCanvasLayout.MAX_PAGES - 1, clamped.targetPage());
        assertTrue(clamped.maxValue() > clamped.minValue());

        BentoPage page = new BentoPage(0, "Test", List.of());
        assertTrue(BentoCanvasLayout.canPlaceWidget(page, 0, 0, 6, 4, -1));
        page = BentoCanvasLayout.upsertWidget(page, new BentoWidget(1, WidgetKind.READOUT, 0, 0, 6, 4, "A", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0));
        assertFalse(BentoCanvasLayout.canPlaceWidget(page, 5, 3, 2, 2, -1));
        assertTrue(BentoCanvasLayout.canPlaceWidget(page, 6, 0, 6, 4, -1));
        // Updating existing widget ignores its own footprint
        assertTrue(BentoCanvasLayout.canPlaceWidget(page, 0, 0, 6, 4, 1));

        // Enforce MAX_WIDGETS_PER_PAGE = 12
        BentoPage full = new BentoPage(0, "Full", List.of());
        for (int i = 0; i < BentoCanvasLayout.MAX_WIDGETS_PER_PAGE; i++) {
            int id = i + 1;
            full = BentoCanvasLayout.upsertWidget(full,
                    new BentoWidget(id, WidgetKind.BUTTON, i, 0, 1, 1, "B" + id, 1, ButtonAction.MOMENTARY, 0, 0, 1, 0));
        }
        assertEquals(BentoCanvasLayout.MAX_WIDGETS_PER_PAGE, full.widgets().size());
        assertFalse(BentoCanvasLayout.canPlaceWidget(full, 0, 1, 1, 1, -1));
    }

    @Test
    void sliderAndTerminalAndPageResolutionMath() {
        BentoWidget horiz = new BentoWidget(1, WidgetKind.SLIDER, 0, 0, 12, 2, "Throttle", 1, ButtonAction.MOMENTARY, 0, 0, 100, 0);
        assertEquals(0.0, BentoCanvasLayout.computeSliderValue(horiz, 0.0, 0.5), 1e-6);
        assertEquals(75.0, BentoCanvasLayout.computeSliderValue(horiz, 0.75, 0.5), 1e-6);

        BentoWidget vert = new BentoWidget(2, WidgetKind.SLIDER, 0, 0, 2, 10, "Mix", 2, ButtonAction.MOMENTARY, 0, -10, 10, 0);
        // Bottom -> min (-10), Top -> max (+10)
        assertEquals(-10.0, BentoCanvasLayout.computeSliderValue(vert, 0.5, 1.0), 1e-6);
        assertEquals(10.0, BentoCanvasLayout.computeSliderValue(vert, 0.5, 0.0), 1e-6);
        assertEquals(0.0, BentoCanvasLayout.computeSliderValue(vert, 0.5, 0.5), 1e-6);

        assertEquals(0, BentoCanvasLayout.computeTerminalRow(0.0, 4));
        assertEquals(3, BentoCanvasLayout.computeTerminalRow(0.99, 4));

        // Change-driven override vs lockPageToWire
        assertEquals(1, BentoCanvasLayout.resolveActivePage(1, true, 2.0, 2, false));
        assertEquals(3, BentoCanvasLayout.resolveActivePage(1, true, 3.0, 2, false));
        assertEquals(2, BentoCanvasLayout.resolveActivePage(1, true, 2.0, 2, true));
        assertEquals(1, BentoCanvasLayout.resolveActivePage(1, false, 3.0, 2, true));
    }

    @Test
    void portBanksHitTestAndEventFormatting() {
        assertEquals(PortBank.DISPLAY, BentoCanvasLayout.classifyPortBank(0.05, 0.5));
        assertEquals(PortBank.CONTROLS, BentoCanvasLayout.classifyPortBank(0.95, 0.5));
        assertEquals(PortBank.BUS, BentoCanvasLayout.classifyPortBank(0.5, 0.95));
        assertEquals(PortBank.ALL, BentoCanvasLayout.classifyPortBank(0.5, 0.5));

        assertTrue(BentoCanvasLayout.portBelongsToBank("In_1", PortBank.DISPLAY));
        assertFalse(BentoCanvasLayout.portBelongsToBank("Out_1", PortBank.DISPLAY));
        assertTrue(BentoCanvasLayout.portBelongsToBank("Out_1", PortBank.CONTROLS));
        assertFalse(BentoCanvasLayout.portBelongsToBank("In_1", PortBank.CONTROLS));
        assertTrue(BentoCanvasLayout.portBelongsToBank("ScreenFeed", PortBank.BUS));
        assertTrue(BentoCanvasLayout.portBelongsToBank("TouchEvent", PortBank.BUS));

        CanvasDocument doc = BentoCanvasLayout.presetFourButtons();
        HitResult hr = BentoCanvasLayout.hitTest(doc.page(0), 0.95, 0.05);
        assertNotNull(hr);
        assertEquals(WidgetKind.FOCUS_BUTTON, hr.widget().kind());

        String evt = BentoCanvasLayout.formatTouchEvent(1, hr.widget(), 1.0, 0.25, 0.75);
        assertTrue(evt.contains("p=1;"));
        assertTrue(evt.contains("k=focus;"));
        assertTrue(evt.contains("v=1.000;"));
    }

    @Test
    void projectHitToUvCentersOnAllOrientations() {
        for (MountFace face : MountFace.values()) {
            for (MountFacing facing : MountFacing.values()) {
                double[] uv = BentoCanvasLayout.projectHitToUv(face, facing, 0.5, 0.5, 0.5);
                assertNotNull(uv);
                assertEquals(0.5, uv[0], 1e-6);
                assertEquals(0.5, uv[1], 1e-6);
            }
        }
        // On wall south, +X is right (u > 0.5) and +Y is up (v < 0.5)
        double[] tr = BentoCanvasLayout.projectHitToUv(MountFace.WALL, MountFacing.SOUTH, 0.8, 0.8, 0.125);
        assertTrue(tr[0] > 0.5);
        assertTrue(tr[1] < 0.5);
    }

    @Test
    void blockModelsAreInBoundsAndBlockstateHas72Variants() throws Exception {
        Path bsPath = Path.of("src/main/resources/assets/create_brasswire/blockstates/wire_touchscreen.json");
        assertTrue(Files.isRegularFile(bsPath));
        String bs = Files.readString(bsPath);
        int count = 0;
        Matcher vm = Pattern.compile("\"depth=[^\"]+\"\\s*:").matcher(bs);
        while (vm.find()) {
            count++;
        }
        assertEquals(72, count, "Expected 3 faces x 4 facings x 2 styles x 3 depths = 72 variants");

        Pattern numArr = Pattern.compile("\"(?:from|to)\"\\s*:\\s*\\[([^]]+)]");
        List<String> modelNames = new ArrayList<>();
        for (String style : new String[]{"crt", "glass"}) {
            for (String depth : new String[]{"back", "middle", "front"}) {
                modelNames.add("wire_touchscreen_" + style + "_" + depth + ".json");
            }
        }
        for (String name : modelNames) {
            Path mp = Path.of("src/main/resources/assets/create_brasswire/models/block/" + name);
            assertTrue(Files.isRegularFile(mp), "Missing model: " + mp);
            String json = Files.readString(mp);
            Matcher m = numArr.matcher(json);
            while (m.find()) {
                for (String part : m.group(1).split(",")) {
                    double v = Double.parseDouble(part.trim());
                    assertTrue(v >= 0.0 && v <= 16.0, name + " element coord out of [0..16]: " + v);
                }
            }
            if (name.contains("_glass_")) {
                assertTrue(json.contains("\"minecraft:translucent\""), name + " must use translucent render_type");
                assertTrue(json.contains("\"tintindex\": 0"), name + " must declare tintindex: 0");
                assertTrue(json.contains("touchscreen_glass_back_ports"), name + " must include rear port micro-tabs");
            }
        }
        // Front depth + topmost BER text layer (1.30 * (14/16)/120 = 0.00948) must remain strictly inside 0.5
        float maxFrontZ = BentoCanvasLayout.PlacementDepth.FRONT.frontSurfaceZ() + (1.30f * (14.0f / 16.0f) / 120.0f);
        assertTrue(maxFrontZ < 0.5f, "Front depth BER text layer must not overhang block boundary: " + maxFrontZ);
    }

    @Test
    void wrapTextHandlesParagraphsBoundariesOverlongTokensAndLineCap() {
        assertTrue(BentoCanvasLayout.wrapText(null, 12).isEmpty());
        assertTrue(BentoCanvasLayout.wrapText("", 12).isEmpty());

        List<String> wrapped = BentoCanvasLayout.wrapText("hello world\n\nalpha beta gamma", 11);
        assertEquals(List.of("hello world", "", "alpha beta", "gamma"), wrapped);

        List<String> hard = BentoCanvasLayout.wrapText("ABCDEFGHIJKLMNOP", 6);
        assertEquals(List.of("ABCDEF", "GHIJKL", "MNOP"), hard);

        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            if (i > 0) many.append('\n');
            many.append("Line ").append(i);
        }
        assertEquals(BentoCanvasLayout.MAX_WRAPPED_LINES, BentoCanvasLayout.wrapText(many.toString(), 20).size());
    }

    @Test
    void scrollEstimatesZonesTerminalRowsAndTextBoxAliasingWork() {
        assertTrue(BentoCanvasLayout.estimateCharsPerLine(12, 0.58) >= 12);
        assertTrue(BentoCanvasLayout.estimateCharsPerLine(2, 0.58) >= 6);
        assertTrue(BentoCanvasLayout.estimateVisibleLines(8, true, 6.8) >= 8);
        assertEquals(1, BentoCanvasLayout.estimateVisibleLines(1, true, 6.8));

        assertEquals(0, BentoCanvasLayout.clampScrollOffset(-5, 10, 4));
        assertEquals(6, BentoCanvasLayout.clampScrollOffset(99, 10, 4));
        assertEquals(0, BentoCanvasLayout.clampScrollOffset(2, 3, 4));

        assertEquals(-1, BentoCanvasLayout.classifyTextBoxScrollDelta(0.5, 0.2));
        assertEquals(0, BentoCanvasLayout.classifyTextBoxScrollDelta(0.5, 0.5));
        assertEquals(1, BentoCanvasLayout.classifyTextBoxScrollDelta(0.5, 0.8));

        assertEquals(0, BentoCanvasLayout.classifyTerminalScrollDelta(0.5, 0.1));
        assertEquals(-1, BentoCanvasLayout.classifyTerminalScrollDelta(0.9, 0.2));
        assertEquals(0, BentoCanvasLayout.classifyTerminalScrollDelta(0.9, 0.5));
        assertEquals(1, BentoCanvasLayout.classifyTerminalScrollDelta(0.9, 0.8));

        assertEquals(-1, BentoCanvasLayout.computeTerminalRow(0.5, 0, 4, 0));
        assertEquals(3, BentoCanvasLayout.computeTerminalRow(0.0, 3, 4, 10));
        assertEquals(6, BentoCanvasLayout.computeTerminalRow(0.99, 3, 4, 10));

        assertEquals(WidgetKind.TEXT_BOX, WidgetKind.byName("text_box"));
        BentoPage p0 = new BentoPage(0, "Notes", List.of(
                new BentoWidget(1, WidgetKind.TEXT_BOX, 0, 0, 12, 8, "Log", 2, ButtonAction.MOMENTARY, 0, 0, 1, 0)
        ));
        CanvasDocument doc = BentoCanvasLayout.defaultDocument().withPage(p0);
        assertEquals("Log", doc.findChannelLabel(2, false));
        assertEquals("", doc.findChannelLabel(2, true));
    }

    @Test
    void portBankAnchorsRoundTripAcrossAllTwelveOrientationsAndFanOutCleanly() {
        assertEquals(PortBank.DISPLAY, BentoCanvasLayout.primaryBankForPort("In_1"));
        assertEquals(PortBank.DISPLAY, BentoCanvasLayout.primaryBankForPort("Color"));
        assertEquals(PortBank.CONTROLS, BentoCanvasLayout.primaryBankForPort("Out_3"));
        assertEquals(PortBank.CONTROLS, BentoCanvasLayout.primaryBankForPort("TouchX"));
        assertEquals(PortBank.BUS, BentoCanvasLayout.primaryBankForPort("ScreenFeed"));
        assertEquals(PortBank.BUS, BentoCanvasLayout.primaryBankForPort("TouchEvent"));
        assertEquals(PortBank.BUS, BentoCanvasLayout.primaryBankForPort("Page"));

        com.exotria.createbrasswire.core.value.Vec3d target = new com.exotria.createbrasswire.core.value.Vec3d(0.5, 1.5, 0.5);
        for (MountFace face : MountFace.values()) {
            for (MountFacing facing : MountFacing.values()) {
                for (BentoCanvasLayout.PlacementDepth depth : BentoCanvasLayout.PlacementDepth.values()) {
                    for (PortBank bank : new PortBank[]{PortBank.DISPLAY, PortBank.CONTROLS, PortBank.BUS}) {
                        List<com.exotria.createbrasswire.core.value.Vec3d> existing = new ArrayList<>();
                        for (int k = 0; k < 5; k++) {
                            com.exotria.createbrasswire.core.value.Vec3d anchor =
                                    BentoCanvasLayout.computePortBankAnchor(face, facing, depth, bank, target, existing);
                            assertNotNull(anchor);
                            double[] uv = BentoCanvasLayout.projectHitToFaceUv(face, facing, anchor.x(), anchor.y(), anchor.z());
                            assertNotNull(uv);
                            assertEquals(bank, BentoCanvasLayout.classifyPortBank(uv[0], uv[1]),
                                    "Anchor for " + bank + " on " + face + "/" + facing + "/" + depth + " landed in wrong bank");
                            for (com.exotria.createbrasswire.core.value.Vec3d prev : existing) {
                                double dx = anchor.x() - prev.x();
                                double dy = anchor.y() - prev.y();
                                double dz = anchor.z() - prev.z();
                                assertTrue(Math.sqrt(dx * dx + dy * dy + dz * dz) >= 0.74 / 16.0,
                                        "Pins crowded on " + bank + " " + face + "/" + facing);
                            }
                            existing.add(anchor);
                        }
                    }
                }
            }
        }
    }

    @Test
    void touchscreenUiTranslationKeysExistAndHintsStayCompact() throws Exception {
        Path langPath = Path.of("src/main/resources/assets/create_brasswire/lang/en_us.json");
        assertTrue(Files.isRegularFile(langPath), "en_us.json must exist");

        Pattern entryPattern = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        java.util.Map<String, String> entries = new java.util.HashMap<>();
        Matcher entryMatcher = entryPattern.matcher(Files.readString(langPath));
        while (entryMatcher.find()) {
            entries.put(entryMatcher.group(1), entryMatcher.group(2));
        }

        Pattern keyPattern = Pattern.compile("Component\\.translatable\\(\\s*\"((?:screen|ui)\\.create_brasswire\\.[^\"]+)\"");
        List<Path> screenFiles = List.of(
                Path.of("src/main/java/com/exotria/createbrasswire/client/screen/WireTouchscreenConfigScreen.java"),
                Path.of("src/main/java/com/exotria/createbrasswire/client/screen/WireTouchscreenFocusScreen.java")
        );
        for (Path screenPath : screenFiles) {
            assertTrue(Files.isRegularFile(screenPath), "Missing screen source: " + screenPath);
            Matcher m = keyPattern.matcher(Files.readString(screenPath));
            while (m.find()) {
                String key = m.group(1);
                String val = entries.get(key);
                assertNotNull(val, "Missing translation key " + key + " referenced in " + screenPath.getFileName());
                assertFalse(val.isBlank(), "Blank translation value for " + key);
            }
        }

        String focusHint = entries.get("screen.create_brasswire.touchscreen.focus_hint");
        assertNotNull(focusHint, "focus_hint translation must exist");
        assertTrue(focusHint.length() <= 38,
                "focus_hint (" + focusHint.length() + " chars) overflows 228px focus panel: " + focusHint);
    }

    @Test
    void reconcileDocumentStatePreservesPagesAndAlignsStyleAndDepth() {
        CanvasDocument base = BentoCanvasLayout.presetRadarAndControls()
                .withTint(0x12AB34, 45)
                .withLockPageToWire(true);
        assertSame(base, BentoCanvasLayout.reconcileDocumentState(
                base,
                BentoCanvasLayout.PanelStyle.BRASS_CRT,
                BentoCanvasLayout.PlacementDepth.BACK
        ));
        assertSame(base, BentoCanvasLayout.reconcileDocumentState(base, null, null));

        CanvasDocument updated = BentoCanvasLayout.reconcileDocumentState(
                base,
                BentoCanvasLayout.PanelStyle.HUD_GLASS,
                BentoCanvasLayout.PlacementDepth.FRONT
        );
        assertEquals(BentoCanvasLayout.PanelStyle.HUD_GLASS, updated.style());
        assertEquals(BentoCanvasLayout.PlacementDepth.FRONT, updated.depth());
        assertEquals(base.title(), updated.title());
        assertEquals(base.theme(), updated.theme());
        assertEquals(0x12AB34, updated.glassTintRgb());
        assertEquals(45, updated.glassOpacityPct());
        assertTrue(updated.lockPageToWire());
        assertEquals(base.pages(), updated.pages());
    }

    @Test
    void ledgerPresetPortBanksAndOutputAliasingWork() {
        assertEquals(WidgetKind.LEDGER, WidgetKind.byName("ledger"));

        CanvasDocument preset = BentoCanvasLayout.presetLedgerSheet();
        assertTrue(preset.hasWidgetOfKind(WidgetKind.LEDGER));
        assertFalse(BentoCanvasLayout.presetFourButtons().hasWidgetOfKind(WidgetKind.LEDGER));
        assertEquals("Ledger B4", preset.findChannelLabel(1, true));

        com.exotria.createbrasswire.core.value.WireValue[] inputs = new com.exotria.createbrasswire.core.value.WireValue[16];
        inputs[0] = com.exotria.createbrasswire.core.value.WireValue.ofNumber(12.0);
        inputs[1] = com.exotria.createbrasswire.core.value.WireValue.ofNumber(8.0);
        var snap = com.exotria.createbrasswire.core.screen.WireScreenLedger.evaluate(preset.ledger(), inputs, 1, 3);
        assertTrue(snap.hasOutputBinding(1));
        assertEquals(20.0, snap.boundOutputValue(1).asNumber(), 1e-9);
        assertEquals(20.0, snap.selectedValue().asNumber(), 1e-9);

        // Toggling Gate checkbox D1 (col=3, row=0) off drops Out_1 to 0.0
        var toggled = preset.ledger().toggleCheckboxAt(3, 0);
        var snapOff = com.exotria.createbrasswire.core.screen.WireScreenLedger.evaluate(toggled, inputs, 1, 3);
        assertEquals(0.0, snapOff.boundOutputValue(1).asNumber(), 1e-9);

        // Ledger port bank membership and primary cable grouping
        assertTrue(BentoCanvasLayout.portBelongsToBank("RowWindow", PortBank.DISPLAY));
        assertTrue(BentoCanvasLayout.portBelongsToBank("RowWindow", PortBank.BUS));
        assertEquals(PortBank.BUS, BentoCanvasLayout.primaryBankForPort("RowWindow"));

        assertTrue(BentoCanvasLayout.portBelongsToBank("SelectedRow", PortBank.CONTROLS));
        assertTrue(BentoCanvasLayout.portBelongsToBank("SelectedCol", PortBank.CONTROLS));
        assertTrue(BentoCanvasLayout.portBelongsToBank("SelectedValue", PortBank.CONTROLS));
        assertTrue(BentoCanvasLayout.portBelongsToBank("SelectedValue", PortBank.BUS));
        assertEquals(PortBank.CONTROLS, BentoCanvasLayout.primaryBankForPort("SelectedRow"));
        assertEquals(PortBank.CONTROLS, BentoCanvasLayout.primaryBankForPort("SelectedCol"));
        assertEquals(PortBank.CONTROLS, BentoCanvasLayout.primaryBankForPort("SelectedValue"));
    }
}

