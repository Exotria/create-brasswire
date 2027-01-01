package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.analog.RedstoneSideConfig;
import com.exotria.createbrasswire.core.analog.RedstoneSideConfig.RelativeSide;
import com.exotria.createbrasswire.core.analog.RedstoneSideConfig.SurfaceMount;
import com.exotria.createbrasswire.core.analog.RedstoneSideConfig.WorldSide;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RedstoneSideConfigTest {

    @Test
    void relativeToWorldSideIsBijectiveAcrossAllTwelveOrientations() {
        WorldSide[] horizontals = {WorldSide.NORTH, WorldSide.SOUTH, WorldSide.WEST, WorldSide.EAST};
        for (SurfaceMount mount : SurfaceMount.values()) {
            for (WorldSide facing : horizontals) {
                Set<WorldSide> mapped = EnumSet.noneOf(WorldSide.class);
                for (RelativeSide rel : RelativeSide.values()) {
                    WorldSide world = RedstoneSideConfig.resolveWorldSide(mount, facing, rel);
                    assertTrue(mapped.add(world), "Duplicate world side for " + mount + "/" + facing + "/" + rel);
                    assertEquals(rel, RedstoneSideConfig.resolveRelativeSide(mount, facing, world),
                            "Inverse mapping mismatch for " + mount + "/" + facing + "/" + rel);
                }
                assertEquals(6, mapped.size());
            }
        }
    }

    @Test
    void wallAndFloorOrientationsMatchViewerPerspective() {
        // Wall facing SOUTH (+Z): viewer looks North (-Z) at the board
        assertEquals(WorldSide.NORTH, RedstoneSideConfig.resolveWorldSide(SurfaceMount.WALL, WorldSide.SOUTH, RelativeSide.BACK));
        assertEquals(WorldSide.SOUTH, RedstoneSideConfig.resolveWorldSide(SurfaceMount.WALL, WorldSide.SOUTH, RelativeSide.FRONT));
        assertEquals(WorldSide.UP, RedstoneSideConfig.resolveWorldSide(SurfaceMount.WALL, WorldSide.SOUTH, RelativeSide.TOP));
        assertEquals(WorldSide.DOWN, RedstoneSideConfig.resolveWorldSide(SurfaceMount.WALL, WorldSide.SOUTH, RelativeSide.BOTTOM));
        assertEquals(WorldSide.WEST, RedstoneSideConfig.resolveWorldSide(SurfaceMount.WALL, WorldSide.SOUTH, RelativeSide.LEFT));
        assertEquals(WorldSide.EAST, RedstoneSideConfig.resolveWorldSide(SurfaceMount.WALL, WorldSide.SOUTH, RelativeSide.RIGHT));

        // Floor facing SOUTH (placed by player looking North): Back is beneath (DOWN), Front is above (UP), Top is North
        assertEquals(WorldSide.DOWN, RedstoneSideConfig.resolveWorldSide(SurfaceMount.FLOOR, WorldSide.SOUTH, RelativeSide.BACK));
        assertEquals(WorldSide.UP, RedstoneSideConfig.resolveWorldSide(SurfaceMount.FLOOR, WorldSide.SOUTH, RelativeSide.FRONT));
        assertEquals(WorldSide.NORTH, RedstoneSideConfig.resolveWorldSide(SurfaceMount.FLOOR, WorldSide.SOUTH, RelativeSide.TOP));
        assertEquals(WorldSide.SOUTH, RedstoneSideConfig.resolveWorldSide(SurfaceMount.FLOOR, WorldSide.SOUTH, RelativeSide.BOTTOM));
        assertEquals(WorldSide.WEST, RedstoneSideConfig.resolveWorldSide(SurfaceMount.FLOOR, WorldSide.SOUTH, RelativeSide.LEFT));
        assertEquals(WorldSide.EAST, RedstoneSideConfig.resolveWorldSide(SurfaceMount.FLOOR, WorldSide.SOUTH, RelativeSide.RIGHT));
    }

    @Test
    void toggleAndModeGatingWorkAsExpected() {
        int mask = RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK;
        assertTrue(RedstoneSideConfig.hasSide(mask, RelativeSide.BACK));
        assertFalse(RedstoneSideConfig.hasSide(mask, RelativeSide.LEFT));

        mask = RedstoneSideConfig.toggleSide(mask, RelativeSide.LEFT);
        assertTrue(RedstoneSideConfig.hasSide(mask, RelativeSide.BACK));
        assertTrue(RedstoneSideConfig.hasSide(mask, RelativeSide.LEFT));
        assertEquals("Back, Left", RedstoneSideConfig.formatMaskSummary(mask));

        // Write-only mode suppresses inputs even if mask bits are set
        assertFalse(RedstoneSideConfig.allowsInputOn(true, mask, RelativeSide.BACK));
        assertTrue(RedstoneSideConfig.allowsInputOn(false, mask, RelativeSide.BACK));

        // Read-only mode suppresses outputs even if mask bits are set
        assertFalse(RedstoneSideConfig.allowsOutputOn(true, RedstoneSideConfig.MASK_ALL, RelativeSide.FRONT));
        assertTrue(RedstoneSideConfig.allowsOutputOn(false, RedstoneSideConfig.MASK_FRONT, RelativeSide.FRONT));
        assertFalse(RedstoneSideConfig.allowsOutputOn(false, RedstoneSideConfig.MASK_FRONT, RelativeSide.BACK));
    }

    @Test
    void strongestSignalWinsAcrossMultipleBridges() {
        assertEquals(0, RedstoneSideConfig.combineStrongestSignals());
        assertEquals(13, RedstoneSideConfig.combineStrongestSignals(0, 4, 13, 9, 2));
        assertEquals(15, RedstoneSideConfig.combineStrongestSignals(7, 22, 11));
        assertEquals(0, RedstoneSideConfig.combineStrongestSignals(-5, -1, 0));
    }
}
