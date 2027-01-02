package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.BlockKind;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.BlockProbe;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.GlueKind;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.GluePlan;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.GridBox;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.GridPos;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ShipyardGlueLogicTest {

    private static final class MapProbe implements BlockProbe {
        final Map<GridPos, BlockKind> kinds = new HashMap<>();
        final Set<GridPos> glued = new HashSet<>();

        MapProbe solid(int x, int y, int z) {
            kinds.put(new GridPos(x, y, z), BlockKind.SOLID);
            return this;
        }

        MapProbe pad(int x, int y, int z) {
            kinds.put(new GridPos(x, y, z), BlockKind.NON_STICK_PAD);
            return this;
        }

        MapProbe unmovable(int x, int y, int z) {
            kinds.put(new GridPos(x, y, z), BlockKind.UNMOVABLE);
            return this;
        }

        MapProbe alreadyGlued(int x, int y, int z) {
            glued.add(new GridPos(x, y, z));
            return this;
        }

        @Override
        public BlockKind classify(GridPos pos) {
            return kinds.getOrDefault(pos, BlockKind.AIR_OR_FLUID);
        }

        @Override
        public boolean isAlreadyGlued(GridPos pos) {
            return glued.contains(pos);
        }
    }

    @Test
    void fluidClassificationMapsHoneyAndSlimeAccurately() {
        assertEquals(GlueKind.HONEY_GLUE, ShipyardGlueLogic.classifyFluid("create:honey", true, false));
        assertEquals(GlueKind.SUPER_GLUE, ShipyardGlueLogic.classifyFluid("create_brasswire:liquid_slime", false, true));
        assertEquals(GlueKind.SUPER_GLUE, ShipyardGlueLogic.classifyFluid("mod:mucilage", false, false));
        assertEquals(GlueKind.NONE, ShipyardGlueLogic.classifyFluid("minecraft:water", false, false));
    }

    @Test
    void recursiveGlueStopsCleanlyAtNonStickPadAndChargesZeroForAlreadyGluedBlocks() {
        MapProbe world = new MapProbe()
                .pad(0, 0, 0)      // Drydock cradle underneath
                .solid(0, 1, 0).alreadyGlued(0, 1, 0)
                .solid(1, 1, 0)
                .solid(2, 1, 0);
        GridBox bounds = new GridBox(-2, 0, -2, 4, 4, 2);

        GluePlan plan = ShipyardGlueLogic.planRecursiveGlue(
                new GridPos(0, 1, 0), bounds, true, false, 32, 512, 25, 1000, world);

        assertTrue(plan.ok());
        assertEquals(3, plan.blocks().size());
        assertEquals(2, plan.newlyGluedCount()); // (0,1,0) already glued -> 0 mB
        assertEquals(50, plan.fluidCostMb());
    }

    @Test
    void recursiveGlueAbortsAtomicallyOnLeakOutsideDrydockUnlessClipAtBoundsEnabled() {
        MapProbe world = new MapProbe()
                .solid(0, 1, 0)
                .solid(1, 1, 0)
                .solid(2, 1, 0); // Touches hangar wall outside maxX=1!
        GridBox bounds = new GridBox(0, 0, 0, 1, 2, 1);

        GluePlan leaked = ShipyardGlueLogic.planRecursiveGlue(
                new GridPos(0, 1, 0), bounds, true, false, 32, 512, 25, 1000, world);
        assertFalse(leaked.ok());
        assertEquals("LEAKS_OUTSIDE_BOUNDS", leaked.faultReason());
        assertEquals(0, leaked.fluidCostMb());
        assertTrue(leaked.blocks().isEmpty());

        GluePlan clipped = ShipyardGlueLogic.planRecursiveGlue(
                new GridPos(0, 1, 0), bounds, true, true, 32, 512, 25, 1000, world);
        assertTrue(clipped.ok());
        assertEquals(2, clipped.blocks().size());
        assertEquals(50, clipped.fluidCostMb());
    }

    @Test
    void unmovableBlockAndLowFluidAndConfigKillSwitchAbortSafely() {
        MapProbe world = new MapProbe()
                .solid(0, 1, 0)
                .unmovable(1, 1, 0);
        GridBox bounds = new GridBox(-2, 0, -2, 2, 2, 2);

        GluePlan unmov = ShipyardGlueLogic.planRecursiveGlue(
                new GridPos(0, 1, 0), bounds, true, false, 32, 512, 25, 1000, world);
        assertFalse(unmov.ok());
        assertEquals("UNMOVABLE_BLOCK", unmov.faultReason());

        GluePlan disabled = ShipyardGlueLogic.planRecursiveGlue(
                new GridPos(0, 1, 0), bounds, false, false, 32, 512, 25, 1000, world);
        assertFalse(disabled.ok());
        assertEquals("RECURSIVE_DISABLED", disabled.faultReason());

        MapProbe hull = new MapProbe().solid(0, 1, 0).solid(1, 1, 0).solid(2, 1, 0);
        GluePlan lowFluid = ShipyardGlueLogic.planRecursiveGlue(
                new GridPos(0, 1, 0), bounds, true, false, 32, 512, 25, 40, hull);
        assertFalse(lowFluid.ok());
        assertEquals("LOW_GLUE_FLUID", lowFluid.faultReason());
        assertEquals(0, lowFluid.fluidCostMb());
    }

    @Test
    void boxGlueEnforcesSpanAndBlockLimits() {
        MapProbe world = new MapProbe()
                .solid(0, 0, 0)
                .solid(1, 0, 0)
                .solid(0, 1, 0);
        GridBox okBox = new GridBox(0, 0, 0, 1, 1, 0);
        GluePlan ok = ShipyardGlueLogic.planBoxGlue(okBox, 32, 10, 25, 200, world);
        assertTrue(ok.ok());
        assertEquals(3, ok.newlyGluedCount());
        assertEquals(75, ok.fluidCostMb());

        GluePlan tooMany = ShipyardGlueLogic.planBoxGlue(okBox, 32, 2, 25, 200, world);
        assertFalse(tooMany.ok());
        assertEquals("EXCEEDS_BLOCK_LIMIT", tooMany.faultReason());

        GridBox huge = new GridBox(0, 0, 0, 40, 0, 0);
        GluePlan tooWide = ShipyardGlueLogic.planBoxGlue(huge, 32, 512, 25, 5000, world);
        assertFalse(tooWide.ok());
        assertEquals("EXCEEDS_SPAN_LIMIT", tooWide.faultReason());
    }

    @Test
    void comedicSquirtArcRisesMidFlightAndLandsAtTarget() {
        Vec3d start = new Vec3d(0, 5, 0);
        Vec3d end = new Vec3d(10, 5, 0);
        List<Vec3d> arc = ShipyardGlueLogic.computeSquirtArc(start, end, 9);
        assertEquals(9, arc.size());
        assertEquals(start.x(), arc.getFirst().x(), 1e-6);
        assertEquals(end.x(), arc.getLast().x(), 1e-6);
        assertTrue(arc.get(4).y() > start.y() + 1.0, "Midpoint should arc noticeably above straight line");
    }
}
