package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.holo.HoloProjectorLogic;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic.FlightTrackBuffer;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic.HoloMode;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic.TopoGrid;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HoloProjectorLogicTest {

    @Test
    void autoSelectsBillboardTextModeWhenTextWiredAndClampsOffsetAndScale() {
        assertEquals(HoloMode.BILLBOARD_TEXT, HoloProjectorLogic.resolveMode(0, false, 0, true));
        assertEquals(HoloMode.TOPO_TABLE, HoloProjectorLogic.resolveMode(2, true, 0, true));
        assertEquals(HoloMode.FLIGHT_PLAYBACK, HoloProjectorLogic.resolveMode(0, false, 3, true));

        Vec3d clamped = HoloProjectorLogic.clampOffset(new Vec3d(100, 0, 0));
        assertEquals(16.0, clamped.x(), 1e-4);
        assertEquals(0.1, HoloProjectorLogic.clampScale(0.01), 1e-4);
        assertEquals(4.0, HoloProjectorLogic.clampScale(99.0), 1e-4);
    }

    @Test
    void colorParserAcceptsHexStringsNamedColorsPaletteAndRgbVectors() {
        assertEquals(0x11AAEE, HoloProjectorLogic.parseColorRgb(WireValue.ofString("#11AAEE"), 0));
        assertEquals(0x52E67A, HoloProjectorLogic.parseColorRgb(WireValue.ofString("emerald"), 0));
        assertEquals(0xF25454, HoloProjectorLogic.parseColorRgb(WireValue.ofNumber(4), 0));
        assertEquals(0xFF8000, HoloProjectorLogic.parseColorRgb(WireValue.ofVector(new Vec3d(1.0, 0.502, 0.0)), 0));
    }

    @Test
    void topoGridNormalizesReliefAndProjectsWorldPinsOntoTable() {
        double[] heights = {60, 64, 68, 72};
        TopoGrid grid = HoloProjectorLogic.buildTopoGrid(heights, 2, 0.8);
        assertEquals(60.0, grid.minHeight(), 1e-4);
        assertEquals(72.0, grid.maxHeight(), 1e-4);
        assertEquals(0.0, grid.normalizedY()[0], 1e-4);
        assertEquals(0.8, grid.normalizedY()[3], 1e-4);

        Vec3d pin = HoloProjectorLogic.projectWorldPinToTable(
                new Vec3d(0, 64, 0), new Vec3d(16, 66, -32), 32.0, 0.8, 60.0, 72.0, 0.8);
        assertEquals(0.4, pin.x(), 1e-4);
        assertEquals(0.4, pin.y(), 1e-4);
        assertEquals(-0.8, pin.z(), 1e-4);
    }

    @Test
    void flightTrackBufferDeduplicatesCapsAndInterpolatesScrub() {
        FlightTrackBuffer buf = new FlightTrackBuffer(5);
        buf.record(new Vec3d(0, 64, 0));
        buf.record(new Vec3d(0.01, 64, 0)); // deduplicated
        assertEquals(1, buf.size());
        buf.record(new Vec3d(10, 74, 0));
        Vec3d mid = buf.sampleScrub(0.5);
        assertEquals(5.0, mid.x(), 1e-4);
        assertEquals(69.0, mid.y(), 1e-4);

        for (int i = 2; i <= 10; i++) {
            buf.record(new Vec3d(i * 10, 64, 0));
        }
        assertEquals(5, buf.size());
    }
}
