package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.logistics.CompiledManifestData;
import com.exotria.createbrasswire.core.logistics.CompiledManifestData.ManifestRow;
import com.exotria.createbrasswire.core.logistics.ManifestLogic;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.screen.WireScreenManifestBoard;
import com.exotria.createbrasswire.core.screen.WireScreenManifestBoard.BoardGridMetrics;
import com.exotria.createbrasswire.core.screen.WireScreenManifestBoard.ManifestBoardSnapshot;
import com.exotria.createbrasswire.core.screen.WireScreenOscilloscope;
import com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.ScopeSample;
import com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.YRange;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WireScreenModesTest {

    @Test
    void oscilloscopeRingBufferWrapsRespectsTimebaseAndCapsCatchup() {
        WireScreenOscilloscope scope = new WireScreenOscilloscope();
        assertEquals(0, scope.size());

        // Fill past CAPACITY (64) to verify wrap-around chronological ordering
        for (int i = 0; i < 80; i++) {
            scope.pushRaw(2, i, i * 2.0, 0.0);
        }
        assertEquals(WireScreenOscilloscope.CAPACITY, scope.size());
        assertEquals(2, scope.activeChannels());
        assertEquals(16.0, scope.getSample(0, 0), 1e-9);
        assertEquals(79.0, scope.getSample(0, 63), 1e-9);
        assertEquals(32.0, scope.getSample(1, 0), 1e-9);
        assertEquals(158.0, scope.getSample(1, 63), 1e-9);

        // Timebase gating and MAX_CATCHUP_STEPS
        scope.clear();
        ScopeSample s1 = new ScopeSample(1, 10.0, 0, 0, "A", "B", "C", false, 0, 0, false, 0);
        scope.sampleAtGameTick(100L, 4, s1);
        assertEquals(1, scope.size());
        scope.sampleAtGameTick(102L, 4, s1); // < timebase
        assertEquals(1, scope.size());
        scope.sampleAtGameTick(104L, 4, s1); // == timebase
        assertEquals(2, scope.size());
        scope.sampleAtGameTick(1000L, 4, s1); // huge gap capped to MAX_CATCHUP_STEPS
        assertEquals(2 + WireScreenOscilloscope.MAX_CATCHUP_STEPS, scope.size());
    }

    @Test
    void oscilloscopeRangesPidDebugVec3UnpackAndClarityWork() {
        WireScreenOscilloscope scope = new WireScreenOscilloscope();
        ScopeSample flat = new ScopeSample(1, 50.0, 0, 0, "RPM", "CH2", "CH3", false, 0, 0, false, 0);
        scope.pushRaw(1, 50.0, 0, 0);
        YRange flatRange = scope.computeRange(true, 0, 100, flat);
        assertEquals(49.0, flatRange.min(), 1e-6);
        assertEquals(51.0, flatRange.max(), 1e-6);
        assertEquals(0.5f, WireScreenOscilloscope.normalizeY(50.0, flatRange), 1e-4f);

        // Manual override
        YRange manual = scope.computeRange(false, -10.0, 110.0, flat);
        assertEquals(-10.0, manual.min(), 1e-6);
        assertEquals(110.0, manual.max(), 1e-6);

        // Target band swaps reversed min/max and expands auto-range
        WireValue[] vecVals = new WireValue[16];
        vecVals[0] = WireValue.ofVector(new Vec3d(64.0, 62.5, 0.75));
        boolean[] mask = new boolean[16];
        mask[0] = true;
        ScopeSample unpacked = WireScreenOscilloscope.extractScopeSample(
                WireScreenLayout.ScreenConfig.DEFAULT,
                vecVals, mask, null, false,
                true, WireValue.ofNumber(80.0),
                true, WireValue.ofNumber(20.0),
                true, WireValue.ofNumber(0.95)
        );
        assertEquals(3, unpacked.channelCount());
        assertEquals(64.0, unpacked.ch1(), 1e-9);
        assertEquals(62.5, unpacked.ch2(), 1e-9);
        assertEquals(0.75, unpacked.ch3(), 1e-9);
        assertEquals("SP", unpacked.label1());
        assertEquals("PV", unpacked.label2());
        assertEquals("Out", unpacked.label3());
        assertTrue(unpacked.hasTargetBand());
        assertEquals(20.0, unpacked.targetMin(), 1e-9);
        assertEquals(80.0, unpacked.targetMax(), 1e-9);
        assertTrue(unpacked.hasClarity());
        assertEquals("LOCKED", WireScreenOscilloscope.clarityBadge(unpacked.signalClarity()));
        assertEquals("TUNING", WireScreenOscilloscope.clarityBadge(0.65));
        assertEquals("NOISY", WireScreenOscilloscope.clarityBadge(0.25));
        assertEquals(WireScreenOscilloscope.CH1_RGB, WireScreenOscilloscope.clarityColorRgb(0.95));
        assertEquals(WireScreenOscilloscope.CH3_RGB, WireScreenOscilloscope.clarityColorRgb(0.65));

        YRange withBand = scope.computeRange(true, 0, 100, unpacked);
        assertTrue(withBand.min() <= 20.0);
        assertTrue(withBand.max() >= 80.0);
    }

    @Test
    void manifestBoardRoundTripsStructuredFeedSupportsTagsAndFallbackItems() {
        CompiledManifestData manifest = CompiledManifestData.compile("Airship", List.of(
                new ManifestRow(MatchSpec.ofItem("create:brass_ingot"), 20),
                new ManifestRow(MatchSpec.ofTag("minecraft:planks"), 100)
        ));
        StockNetworkSnapshot stock = new StockNetworkSnapshot.Builder("test", "Main", true)
                .add("create:brass_ingot", Set.of(), 20L, false, false)
                .add("minecraft:oak_planks", Set.of("minecraft:planks"), 50L, true, false)
                .build();
        ManifestLogic.EvaluationResult eval = ManifestLogic.evaluateCompiled(manifest, stock);
        ManifestBoardSnapshot board = WireScreenManifestBoard.parseFromFeed(eval.structuredFeed());

        assertEquals(2, board.totalRows());
        assertEquals(1, board.completedRows());
        assertFalse(board.allComplete());
        assertEquals(70.0 / 120.0, board.overallProgress(), 1e-6);
        assertEquals("OK", board.rows().get(0).statusTag());
        assertEquals("AUTO", board.rows().get(1).statusTag());
        assertEquals("1.2k/2k", new WireScreenManifestBoard.ManifestRowEntry(
                MatchSpec.ofItem("minecraft:stone"), 1200, 2000, false, false).compactCount());

        // AUTO mode auto-detects structured manifest feeds
        WireValue[] vals = new WireValue[16];
        vals[0] = WireValue.ofString(eval.structuredFeed());
        boolean[] mask = new boolean[16];
        mask[0] = true;
        WireScreenLayout.ScreenSnapshot autoSnap = WireScreenLayout.compute(
                WireScreenLayout.ScreenConfig.DEFAULT, vals, mask, null, "", false, false,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertEquals(WireScreenLayout.ScreenMode.MANIFEST_BOARD, autoSnap.resolvedMode());
        assertEquals(2, autoSnap.manifestBoard().totalRows());

        // Fallback: direct ITEM_FILTER + adjacent NUMBER stock
        WireValue[] itemVals = new WireValue[16];
        itemVals[0] = WireValue.ofItemFilter(MatchSpec.ofItem("minecraft:iron_ingot", 16));
        itemVals[1] = WireValue.ofNumber(8);
        boolean[] itemMask = new boolean[16];
        itemMask[0] = true;
        itemMask[1] = true;
        ManifestBoardSnapshot fb = WireScreenManifestBoard.extractFromInputs(itemVals, itemMask, WireValue.EMPTY_STRING, false);
        assertEquals(1, fb.totalRows());
        assertEquals(8L, fb.rows().get(0).inStock());
        assertEquals(16, fb.rows().get(0).targetCount());

        // Grid metrics across 1x1, 2x1, and overflow
        BoardGridMetrics solo = WireScreenManifestBoard.computeGridMetrics(120f, 120f, true, 4);
        assertEquals(1, solo.cols());
        assertEquals(4, solo.visibleCount());
        assertEquals(0, solo.overflowCount());

        BoardGridMetrics wide = WireScreenManifestBoard.computeGridMetrics(260f, 120f, true, 10);
        assertEquals(2, wide.cols());
        assertEquals(10, wide.visibleCount());

        BoardGridMetrics overflow = WireScreenManifestBoard.computeGridMetrics(120f, 120f, true, 20);
        assertTrue(overflow.overflowCount() > 0);
        assertEquals(20, overflow.visibleCount() + overflow.overflowCount());
    }

    @Test
    void conditionalScopePortsIconTokensAndLangKeysWork() throws Exception {
        // Default AUTO mode keeps 18 ports (no scope ports)
        assertEquals(18, WireScreenLayout.buildPorts(WireScreenLayout.ScreenConfig.DEFAULT, Set.of(), Set.of()).size());

        // OSCILLOSCOPE mode exposes TargetMin, TargetMax, SignalClarity (21 ports)
        WireScreenLayout.ScreenConfig scopeCfg = new WireScreenLayout.ScreenConfig(
                WireScreenLayout.ScreenMode.OSCILLOSCOPE, WireScreenLayout.PhosphorTheme.GREEN, "",
                new ArrayList<>(), 1, 0, 100, true, List.of(),
                true, 8, 6, WireScreenLayout.DisplayScaleMode.SCALE_UP,
                "", 0.0, 0, false, 75.0, 90.0, false, 4, false
        );
        assertTrue(scopeCfg.hasNonDefaultAdvancedSettings());
        var scopePorts = WireScreenLayout.buildPorts(scopeCfg, Set.of(), Set.of());
        assertEquals(21, scopePorts.size());
        assertTrue(scopePorts.stream().anyMatch(p -> p.id().equals("TargetMin")));
        assertTrue(scopePorts.stream().anyMatch(p -> p.id().equals("TargetMax")));
        assertTrue(scopePorts.stream().anyMatch(p -> p.id().equals("SignalClarity")));

        // Flat-glass icon tokens
        assertEquals("item:minecraft:diamond", WireScreenLayout.extractPrimaryIconToken(
                WireValue.ofItemFilter(MatchSpec.ofItem("minecraft:diamond")), "Item"));
        assertEquals("tag:minecraft:planks", WireScreenLayout.extractPrimaryIconToken(
                WireValue.ofItemFilter(MatchSpec.ofTag("minecraft:planks")), "Tag"));
        assertEquals("fluid:minecraft:water", WireScreenLayout.extractPrimaryIconToken(
                WireValue.ofString("minecraft:water"), "FluidId"));
        assertEquals("effect:minecraft:speed", WireScreenLayout.extractPrimaryIconToken(
                WireValue.ofString("minecraft:speed"), "EffectId"));
        assertEquals("fluid:minecraft:lava", WireScreenLayout.extractPrimaryIconToken(
                WireValue.ofString("fluid:minecraft:lava"), ""));
        assertEquals("", WireScreenLayout.extractPrimaryIconToken(WireValue.ofNumber(42), "RPM"));

        String lang = Files.readString(Path.of("src/main/resources/assets/create_brasswire/lang/en_us.json"));
        assertTrue(lang.contains("\"screen.create_brasswire.wire_screen.scope_tb_btn\""));
        assertTrue(lang.contains("\"screen.create_brasswire.wire_screen.scope_y_auto\""));
        assertTrue(lang.contains("\"screen.create_brasswire.wire_screen.scope_y_manual\""));
        assertTrue(lang.contains("\"screen.create_brasswire.wire_screen.yaxis_label\""));
        assertTrue(lang.contains("\"screen.create_brasswire.wire_screen.annunciator_hint\""));
    }

    @Test
    void annunciatorGridDecodesDigitalInputsBitmasksAndExposesAnyAlarm() {
        var WireScreenAnnunciatorClass = com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.class;
        assertNotNull(WireScreenAnnunciatorClass);

        // Mode serialization & conditional AnyAlarm output port (19 ports total; 8 revealed by default)
        assertEquals(WireScreenLayout.ScreenMode.ANNUNCIATOR_GRID,
                WireScreenLayout.ScreenMode.byName("annunciator"));
        WireScreenLayout.ScreenConfig annCfg = new WireScreenLayout.ScreenConfig(
                WireScreenLayout.ScreenMode.ANNUNCIATOR_GRID,
                WireScreenLayout.PhosphorTheme.RED,
                "Caution",
                List.of("FIRE", "OIL", "FUEL", "RPM", "STRS", "COOL", "ELEC", "HULL"),
                0, 0, 100, false, List.of(),
                true, 8, 6, WireScreenLayout.DisplayScaleMode.SCALE_UP,
                "", 0.0, 0, false, 75.0, 90.0, false
        );
        var ports = WireScreenLayout.buildPorts(annCfg, Set.of(), Set.of());
        assertEquals(19, ports.size());
        assertTrue(ports.stream().anyMatch(p -> p.id().equals("AnyAlarm")
                && p.direction() == com.exotria.createbrasswire.core.port.PortDirection.OUTPUT));
        // Labeling Ch 8 progressively reveals In_9 as well (highestUsed + 1)
        assertEquals(9, ports.stream().filter(p -> p.id().startsWith("In_") && !p.advanced()).count());
        WireScreenLayout.ScreenConfig unlabeledAnnCfg = new WireScreenLayout.ScreenConfig(
                WireScreenLayout.ScreenMode.ANNUNCIATOR_GRID,
                WireScreenLayout.PhosphorTheme.AMBER,
                "", List.of(), 0, 0, 100, false, List.of(),
                true, 8, 6, WireScreenLayout.DisplayScaleMode.SCALE_UP,
                "", 0.0, 0, false, 75.0, 90.0, false
        );
        assertEquals(8, WireScreenLayout.buildPorts(unlabeledAnnCfg, Set.of(), Set.of()).stream()
                .filter(p -> p.id().startsWith("In_") && !p.advanced()).count());

        // Digital inputs: 2 active faults out of 8
        WireValue[] vals = new WireValue[16];
        boolean[] mask = new boolean[16];
        for (int i = 0; i < 8; i++) {
            vals[i] = WireValue.ofNumber((i == 0 || i == 5) ? 1.0 : 0.0);
            mask[i] = true;
        }
        WireScreenLayout.ScreenSnapshot snap = WireScreenLayout.compute(
                annCfg, vals, mask, null, "", false, false,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertEquals(WireScreenLayout.ScreenMode.ANNUNCIATOR_GRID, snap.resolvedMode());
        assertTrue(snap.annunciator().anyAlarm());
        assertFalse(snap.annunciator().bitmaskMode());
        assertEquals(2, snap.annunciator().activeCount());
        assertEquals(8, snap.annunciator().totalTiles());
        assertEquals("2/8 ALARM", snap.annunciator().summaryText());
        assertEquals("FIRE", snap.annunciator().tiles().get(0).label());
        assertTrue(snap.annunciator().tiles().get(0).active());
        assertEquals("COOL", snap.annunciator().tiles().get(5).label());
        assertTrue(snap.annunciator().tiles().get(5).active());
        assertFalse(snap.annunciator().tiles().get(1).active());

        // All clear digital state
        WireValue[] clearVals = new WireValue[16];
        clearVals[0] = WireValue.ZERO;
        boolean[] clearMask = new boolean[16];
        clearMask[0] = true;
        var clearSnap = com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.decode(
                clearVals, clearMask, new String[16]);
        assertFalse(clearSnap.anyAlarm());
        assertFalse(clearSnap.bitmaskMode());
        assertEquals(8, clearSnap.totalTiles());
        assertEquals("ALL CLEAR", clearSnap.summaryText());
        assertEquals("F1", clearSnap.tiles().get(0).label());

        // Numeric bitmask >= 2 decodes directly to tiles
        WireValue[] bmVals = new WireValue[16];
        bmVals[0] = WireValue.ofNumber(0x0205); // bits 0, 2, 9 -> expands to 16 tiles
        boolean[] bmMask = new boolean[16];
        bmMask[0] = true;
        WireScreenLayout.ScreenSnapshot bmSnap = WireScreenLayout.compute(
                annCfg, bmVals, bmMask, null, "", false, false,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO
        );
        assertTrue(bmSnap.annunciator().bitmaskMode());
        assertEquals(16, bmSnap.annunciator().totalTiles());
        assertEquals(3, bmSnap.annunciator().activeCount());
        assertEquals(0x0205, bmSnap.annunciator().rawBitmask());
        assertTrue(bmSnap.annunciator().tiles().get(0).active());
        assertTrue(bmSnap.annunciator().tiles().get(2).active());
        assertTrue(bmSnap.annunciator().tiles().get(9).active());
        assertEquals("0x0205", bmSnap.line2());

        // String bitmasks (hex, 0b, raw binary)
        assertEquals(0x0A, com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.tryParseBitmask(WireValue.ofString("0x0A")));
        assertEquals(0b1011, com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.tryParseBitmask(WireValue.ofString("0b1011")));
        assertEquals(0b1001, com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.tryParseBitmask(WireValue.ofString("1001")));
        assertNull(com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.tryParseBitmask(WireValue.ofNumber(1)));
        assertNull(com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.tryParseBitmask(WireValue.ofNumber(0)));

        // Adaptive grid layout metrics
        var sq8 = com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.computeGridMetrics(120f, 120f, 23f, 6f, 8);
        assertEquals(2, sq8.cols());
        assertEquals(4, sq8.rows());
        var wide8 = com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.computeGridMetrics(260f, 120f, 23f, 6f, 8);
        assertEquals(4, wide8.cols());
        assertEquals(2, wide8.rows());
        var sq16 = com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.computeGridMetrics(120f, 120f, 23f, 6f, 16);
        assertEquals(4, sq16.cols());
        assertEquals(4, sq16.rows());
        var wide16 = com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.computeGridMetrics(360f, 120f, 23f, 6f, 16);
        assertEquals(8, wide16.cols());
        assertEquals(2, wide16.rows());

        // Palettes and unloaded desaturation
        var activeRed = com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.resolvePalette(
                WireScreenLayout.PhosphorTheme.RED, true, false);
        var staleRed = com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.resolvePalette(
                WireScreenLayout.PhosphorTheme.RED, true, true);
        var offTile = com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.resolvePalette(
                WireScreenLayout.PhosphorTheme.RED, false, false);
        assertNotEquals(activeRed.fillArgb(), offTile.fillArgb());
        assertNotEquals(activeRed.fillArgb(), staleRed.fillArgb());
    }

    @Test
    void oscilloscopeSingleShotTriggerFreezeCapturesAndRearms() {
        WireScreenOscilloscope scope = new WireScreenOscilloscope();
        // Pre-fill baseline below threshold 5.0
        for (int t = 0; t < 20; t++) {
            var s = new WireScreenOscilloscope.ScopeSample(1, 1.0, 0, 0, "CH1", "CH2", "CH3", false, 0, 0, false, 0);
            scope.sampleAtGameTick(t, 1, s, WireScreenOscilloscope.TriggerMode.RISING, 5.0);
        }
        assertEquals(WireScreenOscilloscope.TriggerState.ARMED, scope.triggerState());
        assertFalse(scope.isFrozen());

        // Trigger rising edge at tick 20
        var spike = new WireScreenOscilloscope.ScopeSample(1, 8.0, 0, 0, "CH1", "CH2", "CH3", false, 0, 0, false, 0);
        scope.sampleAtGameTick(20, 1, spike, WireScreenOscilloscope.TriggerMode.RISING, 5.0);
        assertEquals(WireScreenOscilloscope.TriggerState.CAPTURING, scope.triggerState());

        // Run remaining 48 post-trigger samples (t=21..68) + post-freeze samples (t=69..80) -> should freeze cleanly
        for (int t = 21; t <= 80; t++) {
            double val = t <= 68 ? 2.0 : 99.0;
            var s = new WireScreenOscilloscope.ScopeSample(1, val, 0, 0, "CH1", "CH2", "CH3", false, 0, 0, false, 0);
            scope.sampleAtGameTick(t, 1, s, WireScreenOscilloscope.TriggerMode.RISING, 5.0);
        }
        assertTrue(scope.isFrozen(), "Single-shot rising trigger must freeze after post-trigger window fills");
        assertEquals(WireScreenOscilloscope.TriggerState.FROZEN, scope.triggerState());
        // Last frozen sample must NOT contain the post-freeze 99.0 value
        assertNotEquals(99.0, scope.getSample(0, scope.size() - 1), 1e-6);
        assertTrue(scope.triggerSampleIndex() >= 0 && scope.triggerSampleIndex() < scope.size());

        // Syncing a new arm nonce re-arms for next transient
        scope.syncArmNonce(0, WireScreenOscilloscope.TriggerMode.RISING);
        scope.syncArmNonce(1, WireScreenOscilloscope.TriggerMode.RISING);
        assertEquals(WireScreenOscilloscope.TriggerState.ARMED, scope.triggerState());
        assertFalse(scope.isFrozen());

        // Falling trigger fires on downward crossing
        scope.sampleAtGameTick(100, 1,
                new WireScreenOscilloscope.ScopeSample(1, 10.0, 0, 0, "CH1", "CH2", "CH3", false, 0, 0, false, 0),
                WireScreenOscilloscope.TriggerMode.FALLING, 5.0);
        scope.sampleAtGameTick(101, 1,
                new WireScreenOscilloscope.ScopeSample(1, 2.0, 0, 0, "CH1", "CH2", "CH3", false, 0, 0, false, 0),
                WireScreenOscilloscope.TriggerMode.FALLING, 5.0);
        assertEquals(WireScreenOscilloscope.TriggerState.CAPTURING, scope.triggerState());
    }
}
