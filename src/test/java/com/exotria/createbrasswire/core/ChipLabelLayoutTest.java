package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.ChipLabelLayout;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChipLabelLayoutTest {

    @Test
    void formatsSingleLineAndTruncatesCleanly() {
        assertEquals("", ChipLabelLayout.formatOneLine(null));
        assertEquals("", ChipLabelLayout.formatOneLine("   \n\t  "));
        assertEquals("RPM PID", ChipLabelLayout.formatOneLine("  RPM\n\t  PID  "));
        assertEquals("EXACT12CHARS", ChipLabelLayout.formatOneLine("EXACT12CHARS"));
        String trimmed = ChipLabelLayout.formatOneLine("SuperLongControllerName");
        assertTrue(trimmed.length() <= ChipLabelLayout.MAX_CHARS + 1);
        assertTrue(trimmed.endsWith(".."));
    }

    @Test
    void allNineSlotsReceiveDistinctNonOverlappingStrips() {
        int allMask = 0x1FF;
        Set<String> occupiedStrips = new HashSet<>();
        for (int slot = 0; slot < 9; slot++) {
            boolean oppFree = ChipLabelLayout.isOppositeGapFree(slot, allMask, 0);
            var placement = ChipLabelLayout.choosePlacement(slot, false, 0, 0, oppFree);
            var strip = ChipLabelLayout.computeStrip(slot, placement);

            // Must fit inside [0..16] block face, clear chip walls (2.0/16), and sit beneath wire terminals (2.25/16)
            assertTrue(strip.vCenterPx() > 0.0f && strip.vCenterPx() < 16.0f);
            assertTrue(strip.uCenterPx() > 0.0f && strip.uCenterPx() < 16.0f);
            assertTrue(strip.heightOffSurfaceBlocks() > 2.0f / 16.0f && strip.heightOffSurfaceBlocks() < 2.25f / 16.0f);

            String key = strip.uCenterPx() + ":" + strip.vCenterPx();
            assertTrue(occupiedStrips.add(key), "Duplicate overlapping strip at " + key + " for slot " + slot);
        }
        assertEquals(9, occupiedStrips.size());
    }

    @Test
    void flipsToOppositeEdgeWhenWiresCrowdPreferredEdgeAndNeighborIsFree() {
        // Slot 0 (bottom-left) alone on the board: prefers BOTTOM_GAP, flips to TOP_GAP if bottom has wires
        assertTrue(ChipLabelLayout.isOppositeGapFree(0, 1 << 0, 0));
        assertEquals(ChipLabelLayout.Placement.TOP_GAP,
                ChipLabelLayout.choosePlacement(0, false, 2, 0, true));

        // If slot 3 (directly above slot 0) is also labeled, opposite gap is NOT free -> stays on BOTTOM_GAP
        assertFalse(ChipLabelLayout.isOppositeGapFree(0, (1 << 0) | (1 << 3), 0));
        assertEquals(ChipLabelLayout.Placement.BOTTOM_GAP,
                ChipLabelLayout.choosePlacement(0, false, 2, 0, false));

        // Dedicated Label Plate always centers on its 4x4 plaque
        assertEquals(ChipLabelLayout.Placement.CENTER_PLAQUE,
                ChipLabelLayout.choosePlacement(4, true, 5, 5, false));
        var plaque = ChipLabelLayout.computeStrip(4, ChipLabelLayout.Placement.CENTER_PLAQUE);
        assertTrue(plaque.heightOffSurfaceBlocks() > 2.0f / 16.0f);
    }
}
