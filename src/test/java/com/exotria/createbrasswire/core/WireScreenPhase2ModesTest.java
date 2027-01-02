package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.screen.WireScreenPhase2Modes;
import com.exotria.createbrasswire.core.screen.WireScreenPhase2Modes.BargraphBankSnapshot;
import com.exotria.createbrasswire.core.screen.WireScreenPhase2Modes.EventLogSnapshot;
import com.exotria.createbrasswire.core.screen.WireScreenPhase2Modes.FlightDisplaySnapshot;
import com.exotria.createbrasswire.core.screen.WireScreenPhase2Modes.ManualBookSnapshot;
import com.exotria.createbrasswire.core.screen.WireScreenPhase2Modes.PixelMatrixSnapshot;
import com.exotria.createbrasswire.core.screen.WireScreenPhase2Modes.PrimitiveKind;
import com.exotria.createbrasswire.core.screen.WireScreenPhase2Modes.VectorRadarSnapshot;
import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Wire Screen Phase 2 Display Modes:
 * Event Log / Black-Box, Bargraph / Tank Bank, Primary Flight Display, Tactical Radar /
 * 32-Primitive Declarative Vector Canvas, 8×8 Pixel Matrix, and Manual / Book Pagination.
 */
class WireScreenPhase2ModesTest {

    @Test
    void eventLogConsumesLogBufferNewestFirstAndClampsRows() {
        LogBuffer buf = LogBuffer.EMPTY
                .append(100L, LogBuffer.SEVERITY_INFO, "Dynamo spun up")
                .append(120L, LogBuffer.SEVERITY_WARN, "Field noise detected")
                .append(140L, LogBuffer.SEVERITY_CRIT, "OVERLOAD");
        EventLogSnapshot snap = WireScreenPhase2Modes.extractEventLog(
                new WireValue[]{WireValue.ofLogBuffer(buf)}, 1);
        assertEquals(3, snap.rows().size());
        assertEquals("OVERLOAD", snap.rows().get(0).text());
        assertEquals(LogBuffer.SEVERITY_CRIT, snap.rows().get(0).severity());
    }

    @Test
    void bargraphAndPrimaryFlightDisplayNormalizeSafely() {
        BargraphBankSnapshot bars = WireScreenPhase2Modes.extractBargraphBank(
                new WireValue[]{WireValue.ofNumber(25), WireValue.ofNumber(75), WireValue.ofNumber(150), WireValue.ofNumber(-10)},
                0b1111, new String[]{"Fuel", "Water", "Steam", "Aux"}, 0.0, 100.0);
        assertEquals(4, bars.bars().size());
        assertEquals(0.25, bars.bars().get(0).normalized(), 1e-6);
        assertEquals(1.0, bars.bars().get(2).normalized(), 1e-6);
        assertEquals(0.0, bars.bars().get(3).normalized(), 1e-6);

        FlightDisplaySnapshot pfd = WireScreenPhase2Modes.extractPrimaryFlightDisplay(new WireValue[]{
                WireValue.ofNumber(12.5), WireValue.ofNumber(-25.0),
                WireValue.ofNumber(128.0), WireValue.ofNumber(18.4), WireValue.ofNumber(-90.0)
        });
        assertEquals(12.5, pfd.pitchDeg(), 1e-6);
        assertEquals(-25.0, pfd.rollDeg(), 1e-6);
        assertEquals(270.0, pfd.headingDeg(), 1e-6);
    }

    @Test
    void tacticalRadarParsesOverlayFeedAndCapsAt32Primitives() {
        String feed = "DOT 0.5 0.5 BASE; RING 0.5 0.5 0.2; BOX 0.1 0.1 0.2 0.2; LINE 0.0 0.0 1.0 1.0; ARROW 0.7 0.3 45";
        VectorRadarSnapshot radar = WireScreenPhase2Modes.extractTacticalRadar(
                new WireValue[]{WireValue.ofVector(new Vec3d(32, 64, -16))}, 1, feed);
        assertEquals(6, radar.primitives().size());
        assertEquals(PrimitiveKind.DOT, radar.primitives().get(0).kind());
        assertEquals(PrimitiveKind.ARROW, radar.primitives().get(5).kind());

        // Enforce hard 32-primitive cap
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 60; i++) huge.append("DOT 0.5 0.5 P").append(i).append(';');
        assertEquals(WireScreenPhase2Modes.MAX_VECTOR_PRIMITIVES,
                WireScreenPhase2Modes.extractTacticalRadar(null, 0, huge.toString()).primitives().size());
    }

    @Test
    void pixelMatrixAndManualBookPaginationWork() {
        // 16-hex-char 8x8 checkerboard
        PixelMatrixSnapshot hexMat = WireScreenPhase2Modes.extractPixelMatrix8x8(null, "AA55AA55AA55AA55");
        assertTrue(hexMat.isLit(0, 0));
        assertFalse(hexMat.isLit(0, 1));
        assertFalse(hexMat.isLit(1, 0));
        assertTrue(hexMat.isLit(1, 1));

        // Numeric row bitmask mode
        PixelMatrixSnapshot numMat = WireScreenPhase2Modes.extractPixelMatrix8x8(
                new WireValue[]{WireValue.ofNumber(0b10000001)}, "");
        assertTrue(numMat.isLit(0, 0));
        assertTrue(numMat.isLit(0, 7));
        assertFalse(numMat.isLit(0, 3));

        ManualBookSnapshot page2 = WireScreenPhase2Modes.extractManualBook(
                "Page one intro text\n---\nPage two reactor startup checklist details", 2, 18, 6);
        assertEquals(2, page2.currentPage());
        assertEquals(2, page2.totalPages());
        assertTrue(page2.wrappedLines().stream().anyMatch(l -> l.contains("reactor")));

        // Verify all 6 new ScreenMode entries resolve cleanly by serializedName
        assertEquals(WireScreenLayout.ScreenMode.EVENT_LOG, WireScreenLayout.ScreenMode.byName("log"));
        assertEquals(WireScreenLayout.ScreenMode.BARGRAPH_BANK, WireScreenLayout.ScreenMode.byName("bars"));
        assertEquals(WireScreenLayout.ScreenMode.PRIMARY_FLIGHT, WireScreenLayout.ScreenMode.byName("pfd"));
        assertEquals(WireScreenLayout.ScreenMode.TACTICAL_RADAR, WireScreenLayout.ScreenMode.byName("radar"));
        assertEquals(WireScreenLayout.ScreenMode.PIXEL_MATRIX, WireScreenLayout.ScreenMode.byName("matrix"));
        assertEquals(WireScreenLayout.ScreenMode.BOOK_MANUAL, WireScreenLayout.ScreenMode.byName("book"));
    }
}
