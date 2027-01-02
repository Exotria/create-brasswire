package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.CanvasDocument;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.MountFace;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.MountFacing;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout.PanelCell;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout.PlaneBasis;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout.ScaleMode;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout.SolvedTile;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout.VirtualCanvasRect;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ScreenSpanningTest {

    @Test
    void planeBasisMatchesProjectHitToUvOnAllTwelveOrientations() {
        for (MountFace face : MountFace.values()) {
            for (MountFacing facing : MountFacing.values()) {
                PlaneBasis b = PlaneBasis.forOrientation(face, facing);
                // Unit length orthogonal axes
                assertEquals(1, Math.abs(b.rightX()) + Math.abs(b.rightY()) + Math.abs(b.rightZ()),
                        face + "/" + facing + " right not unit axis");
                assertEquals(1, Math.abs(b.downX()) + Math.abs(b.downY()) + Math.abs(b.downZ()),
                        face + "/" + facing + " down not unit axis");
                assertEquals(0, b.rightX() * b.downX() + b.rightY() * b.downY() + b.rightZ() * b.downZ(),
                        face + "/" + facing + " right and down not orthogonal");

                double eps = 0.25;
                double[] uvR = BentoCanvasLayout.projectHitToUv(
                        face, facing, 0.5 + b.rightX() * eps, 0.5 + b.rightY() * eps, 0.5 + b.rightZ() * eps);
                double[] uvD = BentoCanvasLayout.projectHitToUv(
                        face, facing, 0.5 + b.downX() * eps, 0.5 + b.downY() * eps, 0.5 + b.downZ() * eps);
                assertNotNull(uvR);
                assertNotNull(uvD);
                assertTrue(uvR[0] > 0.5, face + "/" + facing + " +right did not increase u: " + uvR[0]);
                assertEquals(0.5, uvR[1], 1e-6, face + "/" + facing + " +right changed v: " + uvR[1]);
                assertEquals(0.5, uvD[0], 1e-6, face + "/" + facing + " +down changed u: " + uvD[0]);
                assertTrue(uvD[1] > 0.5, face + "/" + facing + " +down did not increase v: " + uvD[1]);
            }
        }
    }

    @Test
    void spannedUvProjectionMatchesSoloSeamContinuityAndAspectFitMargins() {
        // 1x1 identity parity with BentoCanvasLayout.projectHitToUv
        double[] solo = BentoCanvasLayout.projectHitToUv(MountFace.WALL, MountFacing.SOUTH, 0.7, 0.3, 0.125);
        double[] spanned1 = ScreenSpanLayout.projectSpannedHitToCanvasUv(
                MountFace.WALL, MountFacing.SOUTH, 0, 0, 1, 1, ScaleMode.STRETCH, 0.7, 0.3, 0.125);
        assertNotNull(spanned1);
        assertEquals(solo[0], spanned1[0], 1e-6);
        assertEquals(solo[1], spanned1[1], 1e-6);

        // 2x1 seam continuity between right edge of tile (0,0) and left edge of tile (1,0)
        double[] seamL = ScreenSpanLayout.projectSpannedHitToCanvasUv(
                MountFace.WALL, MountFacing.SOUTH, 0, 0, 2, 1, ScaleMode.STRETCH, 0.9999, 0.5, 0.125);
        double[] seamR = ScreenSpanLayout.projectSpannedHitToCanvasUv(
                MountFace.WALL, MountFacing.SOUTH, 1, 0, 2, 1, ScaleMode.STRETCH, 0.0001, 0.5, 0.125);
        assertNotNull(seamL);
        assertNotNull(seamR);
        assertEquals(seamL[0], seamR[0], 1e-3);
        assertEquals(0.5, seamL[0], 1e-3);
        assertEquals(0.5, seamL[1], 1e-6);

        // 3x2 center tile (1,1) maps cleanly near center
        double[] mid = ScreenSpanLayout.projectSpannedHitToCanvasUv(
                MountFace.WALL, MountFacing.SOUTH, 1, 1, 3, 2, ScaleMode.STRETCH, 0.5, 0.5, 0.125);
        assertNotNull(mid);
        assertEquals(0.5, mid[0], 1e-6);
        assertEquals(23.0 / 30.0, mid[1], 1e-6); // (1.5 - 1/16) / (2 - 2/16) = 23/30

        // ASPECT_FIT rejects letterbox margin on far left of a 3x1 wall
        assertNull(ScreenSpanLayout.projectSpannedHitToCanvasUv(
                MountFace.WALL, MountFacing.SOUTH, 0, 0, 3, 1, ScaleMode.ASPECT_FIT, 0.2, 0.5, 0.125));
        // ASPECT_FIT accepts center tile of a 3x1 wall
        double[] fitCenter = ScreenSpanLayout.projectSpannedHitToCanvasUv(
                MountFace.WALL, MountFacing.SOUTH, 1, 0, 3, 1, ScaleMode.ASPECT_FIT, 0.5, 0.5, 0.125);
        assertNotNull(fitCenter);
        assertEquals(0.5, fitCenter[0], 1e-6);
        assertEquals(0.5, fitCenter[1], 1e-6);
    }

    @Test
    void virtualCanvasRectGeometryAndFocusSizingAreAccurate() {
        VirtualCanvasRect solo = ScreenSpanLayout.computeVirtualCanvasRect(1, 1, 0, 0, ScaleMode.STRETCH);
        assertEquals(-60.0f, solo.originX(), 1e-4f);
        assertEquals(-60.0f, solo.originY(), 1e-4f);
        assertEquals(120.0f, solo.fullW(), 1e-4f);
        assertEquals(120.0f, solo.fullH(), 1e-4f);
        assertEquals(120.0f, solo.activeW(), 1e-4f);

        VirtualCanvasRect leftMaster = ScreenSpanLayout.computeVirtualCanvasRect(2, 1, 0, 0, ScaleMode.STRETCH);
        VirtualCanvasRect rightMaster = ScreenSpanLayout.computeVirtualCanvasRect(2, 1, 1, 0, ScaleMode.STRETCH);
        assertEquals((float) ScreenSpanLayout.PX_PER_BLOCK, leftMaster.originX() - rightMaster.originX(), 1e-3f);
        assertEquals(leftMaster.fullW(), rightMaster.fullW(), 1e-3f);

        VirtualCanvasRect fit = ScreenSpanLayout.computeVirtualCanvasRect(3, 1, 1, 0, ScaleMode.ASPECT_FIT);
        assertEquals(fit.fullH(), fit.activeW(), 1e-3f);
        assertEquals(fit.fullH(), fit.activeH(), 1e-3f);
        assertEquals((fit.fullW() - fit.fullH()) * 0.5f, fit.activeX(), 1e-3f);
        assertEquals(0.0f, fit.activeY(), 1e-3f);

        int[] sq = ScreenSpanLayout.computeFocusCanvasSize(204, 186, 3, 1, ScaleMode.ASPECT_FIT);
        assertEquals(186, sq[0]);
        assertEquals(186, sq[1]);
        int[] wide = ScreenSpanLayout.computeFocusCanvasSize(204, 186, 3, 1, ScaleMode.STRETCH);
        assertEquals(204, wide[0]);
        assertTrue(wide[1] >= 72 && wide[1] < 100);
    }

    @Test
    void solverHandlesSoloUnwiredMixedPassThroughMastersAndShapes() {
        // 1x1 solo
        Map<Long, SolvedTile> solo = ScreenSpanLayout.solve(
                List.of(new PanelCell(0, 0, true, false, false, true)), 8, 6);
        SolvedTile s0 = solo.get(ScreenSpanLayout.packKey(0, 0));
        assertFalse(s0.slave());
        assertEquals(1, s0.spanWidth());
        assertEquals(1, s0.spanHeight());

        // 2x2 unwired Touchscreens -> single 2x2 with top-left canonical master
        List<PanelCell> grid2x2 = new ArrayList<>();
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 2; c++) {
                grid2x2.add(new PanelCell(c, r, true, false, false, true));
            }
        }
        Map<Long, SolvedTile> res2x2 = ScreenSpanLayout.solve(grid2x2, 8, 6);
        assertFalse(res2x2.get(ScreenSpanLayout.packKey(0, 0)).slave());
        assertEquals(2, res2x2.get(ScreenSpanLayout.packKey(0, 0)).spanWidth());
        assertEquals(2, res2x2.get(ScreenSpanLayout.packKey(0, 0)).spanHeight());
        assertTrue(res2x2.get(ScreenSpanLayout.packKey(1, 1)).slave());
        assertEquals(1, res2x2.get(ScreenSpanLayout.packKey(1, 1)).tileCol());
        assertEquals(1, res2x2.get(ScreenSpanLayout.packKey(1, 1)).tileRow());

        // 3x2 mixed: 1 WireTouchscreen at (2,1) + 5 blank WireScreens -> Touchscreen masters all 6
        List<PanelCell> mixed = new ArrayList<>();
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 3; c++) {
                boolean isTouch = (c == 2 && r == 1);
                mixed.add(new PanelCell(c, r, isTouch, false, false, true));
            }
        }
        Map<Long, SolvedTile> resMixed = ScreenSpanLayout.solve(mixed, 8, 6);
        SolvedTile touchTile = resMixed.get(ScreenSpanLayout.packKey(2, 1));
        assertFalse(touchTile.slave());
        assertEquals(3, touchTile.spanWidth());
        assertEquals(2, touchTile.spanHeight());
        assertTrue(resMixed.get(ScreenSpanLayout.packKey(0, 0)).slave());
        assertEquals(2, resMixed.get(ScreenSpanLayout.packKey(0, 0)).masterCol());
        assertEquals(1, resMixed.get(ScreenSpanLayout.packKey(0, 0)).masterRow());

        // Wired WireScreen never absorbs an adjacent unwired WireTouchscreen
        Map<Long, SolvedTile> screenVsTouch = ScreenSpanLayout.solve(List.of(
                new PanelCell(0, 0, false, true, false, true),
                new PanelCell(1, 0, true, false, false, true)
        ), 8, 6);
        assertFalse(screenVsTouch.get(ScreenSpanLayout.packKey(0, 0)).slave());
        assertEquals(1, screenVsTouch.get(ScreenSpanLayout.packKey(0, 0)).spanWidth());
        assertFalse(screenVsTouch.get(ScreenSpanLayout.packKey(1, 0)).slave());
        assertEquals(1, screenVsTouch.get(ScreenSpanLayout.packKey(1, 0)).spanWidth());

        // Wired Touchscreen in center (1,1) of 3x3 stays master
        List<PanelCell> grid3x3 = new ArrayList<>();
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                grid3x3.add(new PanelCell(c, r, true, c == 1 && r == 1, false, true));
            }
        }
        Map<Long, SolvedTile> res3x3 = ScreenSpanLayout.solve(grid3x3, 8, 6);
        SolvedTile center = res3x3.get(ScreenSpanLayout.packKey(1, 1));
        assertFalse(center.slave());
        assertEquals(3, center.spanWidth());
        assertEquals(3, center.spanHeight());
        assertEquals(1, center.tileCol());
        assertEquals(1, center.tileRow());

        // Two wired masters side-by-side in 2x2 never swallow each other
        Map<Long, SolvedTile> twoMasters = ScreenSpanLayout.solve(List.of(
                new PanelCell(0, 0, true, true, false, true),
                new PanelCell(1, 0, true, true, false, true),
                new PanelCell(0, 1, true, false, false, true),
                new PanelCell(1, 1, true, false, false, true)
        ), 8, 6);
        assertFalse(twoMasters.get(ScreenSpanLayout.packKey(0, 0)).slave());
        assertFalse(twoMasters.get(ScreenSpanLayout.packKey(1, 0)).slave());
        assertEquals(2, twoMasters.get(ScreenSpanLayout.packKey(0, 0)).spanWidth()
                * twoMasters.get(ScreenSpanLayout.packKey(0, 0)).spanHeight());
        assertEquals(2, twoMasters.get(ScreenSpanLayout.packKey(1, 0)).spanWidth()
                * twoMasters.get(ScreenSpanLayout.packKey(1, 0)).spanHeight());

        // Configured (unwired) panel stays master when blank panels added above & left
        Map<Long, SolvedTile> cfg = ScreenSpanLayout.solve(List.of(
                new PanelCell(0, 0, true, false, false, true),
                new PanelCell(1, 0, true, false, false, true),
                new PanelCell(0, 1, true, false, false, true),
                new PanelCell(1, 1, true, false, true, true)
        ), 8, 6);
        assertFalse(cfg.get(ScreenSpanLayout.packKey(1, 1)).slave());
        assertEquals(2, cfg.get(ScreenSpanLayout.packKey(1, 1)).spanWidth());
        assertEquals(2, cfg.get(ScreenSpanLayout.packKey(1, 1)).spanHeight());

        // L-shape partitions cleanly with zero overlap
        List<PanelCell> lShape = List.of(
                new PanelCell(0, 0, true, false, false, true),
                new PanelCell(0, 1, true, false, false, true),
                new PanelCell(0, 2, true, false, false, true),
                new PanelCell(1, 2, true, false, false, true)
        );
        Map<Long, SolvedTile> resL = ScreenSpanLayout.solve(lShape, 8, 6);
        assertEquals(4, resL.size());
        SolvedTile l00 = resL.get(ScreenSpanLayout.packKey(0, 0));
        assertFalse(l00.slave());
        assertEquals(1, l00.spanWidth());
        assertEquals(3, l00.spanHeight());
        assertFalse(resL.get(ScreenSpanLayout.packKey(1, 2)).slave());
        assertEquals(1, resL.get(ScreenSpanLayout.packKey(1, 2)).spanWidth());

        // autoSpan = false locks panel to 1x1 solo
        Map<Long, SolvedTile> optOut = ScreenSpanLayout.solve(List.of(
                new PanelCell(0, 0, true, false, false, false),
                new PanelCell(1, 0, true, false, false, true),
                new PanelCell(2, 0, true, false, false, true)
        ), 8, 6);
        assertFalse(optOut.get(ScreenSpanLayout.packKey(0, 0)).slave());
        assertEquals(1, optOut.get(ScreenSpanLayout.packKey(0, 0)).spanWidth());
        assertFalse(optOut.get(ScreenSpanLayout.packKey(1, 0)).slave());
        assertEquals(2, optOut.get(ScreenSpanLayout.packKey(1, 0)).spanWidth());

        // Oversized 10x1 row respects maxW = 8 cap
        List<PanelCell> row10 = new ArrayList<>();
        for (int c = 0; c < 10; c++) {
            row10.add(new PanelCell(c, 0, true, false, false, true));
        }
        Map<Long, SolvedTile> res10 = ScreenSpanLayout.solve(row10, 8, 6);
        assertEquals(8, res10.get(ScreenSpanLayout.packKey(0, 0)).spanWidth());
        assertEquals(2, res10.get(ScreenSpanLayout.packKey(8, 0)).spanWidth());
    }

    @Test
    void spanAwareTextEstimatorsDocumentDefaultsAndLangKeysWork() throws Exception {
        assertEquals(
                BentoCanvasLayout.estimateCharsPerLine(6, 0.58),
                BentoCanvasLayout.estimateCharsPerLine(6, 0.58, 1, 1, ScaleMode.STRETCH)
        );
        assertEquals(
                BentoCanvasLayout.estimateVisibleLines(6, true, 6.8),
                BentoCanvasLayout.estimateVisibleLines(6, true, 6.8, 1, 1, ScaleMode.STRETCH)
        );
        assertTrue(BentoCanvasLayout.estimateCharsPerLine(6, 0.58, 3, 2, ScaleMode.STRETCH)
                > BentoCanvasLayout.estimateCharsPerLine(6, 0.58, 1, 1, ScaleMode.STRETCH));
        assertTrue(BentoCanvasLayout.estimateVisibleLines(6, true, 6.8, 3, 2, ScaleMode.STRETCH)
                > BentoCanvasLayout.estimateVisibleLines(6, true, 6.8, 1, 1, ScaleMode.STRETCH));

        CanvasDocument doc = BentoCanvasLayout.defaultDocument();
        assertEquals(2, doc.schemaVersion());
        assertTrue(doc.autoSpan());
        assertEquals(ScaleMode.STRETCH, doc.scaleMode());

        CanvasDocument updated = doc.withAutoSpan(false).withScaleMode(ScaleMode.ASPECT_FIT).withTitle("Bridge");
        assertFalse(updated.autoSpan());
        assertEquals(ScaleMode.ASPECT_FIT, updated.scaleMode());
        assertEquals("Bridge", updated.title());

        String lang = Files.readString(Path.of("src/main/resources/assets/create_brasswire/lang/en_us.json"));
        assertTrue(lang.contains("\"screen.create_brasswire.touchscreen.auto_span_btn\""));
        assertTrue(lang.contains("\"screen.create_brasswire.touchscreen.scale_btn\""));
    }

    @Test
    void perPanelMaxSpanCapsAndWireScreenLangKeysWork() throws Exception {
        // 4x2 wall where wired master at (0,0) caps itself to maxW=2, maxH=1
        List<PanelCell> cells = new ArrayList<>();
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 4; c++) {
                if (c == 0 && r == 0) {
                    cells.add(new PanelCell(c, r, false, true, true, true, 2, 1));
                } else {
                    cells.add(new PanelCell(c, r, false, false, false, true));
                }
            }
        }
        Map<Long, SolvedTile> solved = ScreenSpanLayout.solve(cells, 8, 6);
        SolvedTile master = solved.get(ScreenSpanLayout.packKey(0, 0));
        assertFalse(master.slave());
        assertEquals(2, master.spanWidth());
        assertEquals(1, master.spanHeight());
        assertTrue(solved.get(ScreenSpanLayout.packKey(1, 0)).slave());
        assertEquals(0, solved.get(ScreenSpanLayout.packKey(1, 0)).masterCol());
        assertFalse(solved.get(ScreenSpanLayout.packKey(2, 0)).slave());
        assertEquals(2, solved.get(ScreenSpanLayout.packKey(2, 0)).spanWidth());
        assertEquals(2, solved.get(ScreenSpanLayout.packKey(2, 0)).spanHeight());

        String lang = Files.readString(Path.of("src/main/resources/assets/create_brasswire/lang/en_us.json"));
        assertTrue(lang.contains("\"screen.create_brasswire.wire_screen.auto_bind_on\""));
        assertTrue(lang.contains("\"screen.create_brasswire.wire_screen.max_w_btn\""));
        assertTrue(lang.contains("\"screen.create_brasswire.wire_screen.backing_ports_label\""));
        assertTrue(lang.contains("\"screen.create_brasswire.wire_screen.thr_high\""));
    }
}
