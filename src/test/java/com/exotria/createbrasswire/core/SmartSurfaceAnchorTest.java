package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor;
import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.Box3d;
import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.ExitStubPlan;
import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.SurfaceHit;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SmartSurfaceAnchorTest {

    @Test
    void unitCubeSnapsCenteredOnAllSixCardinalFaces() {
        List<Box3d> cube = List.of(Box3d.UNIT_CUBE);
        Vec3d[] targets = {
                new Vec3d(3.0, 0.5, 0.5),
                new Vec3d(-2.0, 0.5, 0.5),
                new Vec3d(0.5, 3.0, 0.5),
                new Vec3d(0.5, -2.0, 0.5),
                new Vec3d(0.5, 0.5, 3.0),
                new Vec3d(0.5, 0.5, -2.0)
        };
        Vec3d[] expectedNormals = {
                new Vec3d(1, 0, 0),
                new Vec3d(-1, 0, 0),
                new Vec3d(0, 1, 0),
                new Vec3d(0, -1, 0),
                new Vec3d(0, 0, 1),
                new Vec3d(0, 0, -1)
        };
        Vec3d[] expectedPoints = {
                new Vec3d(1.0, 0.5, 0.5),
                new Vec3d(0.0, 0.5, 0.5),
                new Vec3d(0.5, 1.0, 0.5),
                new Vec3d(0.5, 0.0, 0.5),
                new Vec3d(0.5, 0.5, 1.0),
                new Vec3d(0.5, 0.5, 0.0)
        };

        for (int i = 0; i < targets.length; i++) {
            SurfaceHit hit = SmartSurfaceAnchor.snapToBoxes(cube, targets[i], List.of());
            assertEquals(expectedNormals[i], hit.normal());
            assertEquals(expectedPoints[i].x(), hit.point().x(), 1e-6);
            assertEquals(expectedPoints[i].y(), hit.point().y(), 1e-6);
            assertEquals(expectedPoints[i].z(), hit.point().z(), 1e-6);
        }
    }

    @Test
    void nonFullShapesSnapToExactSurfaceNeverFloatingCenter() {
        // Bottom slab: [0,0,0]..[1,0.5,1]
        List<Box3d> slab = List.of(new Box3d(0.0, 0.0, 0.0, 1.0, 0.5, 1.0));
        SurfaceHit slabSide = SmartSurfaceAnchor.snapToBoxes(slab, new Vec3d(2.5, 0.5, 0.5), List.of());
        assertEquals(new Vec3d(1, 0, 0), slabSide.normal());
        assertEquals(1.0, slabSide.point().x(), 1e-6);
        assertTrue(slabSide.point().y() > 0.0 && slabSide.point().y() <= 0.5 - SmartSurfaceAnchor.CORNER_INSET + 1e-6,
                "Slab side anchor must stay inside bottom half: " + slabSide.point());

        SurfaceHit slabTop = SmartSurfaceAnchor.snapToBoxes(slab, new Vec3d(0.5, 3.0, 0.5), List.of());
        assertEquals(new Vec3d(0, 1, 0), slabTop.normal());
        assertEquals(0.5, slabTop.point().y(), 1e-6);

        // Chest: [1/16, 0, 1/16]..[15/16, 14/16, 15/16]
        List<Box3d> chest = List.of(new Box3d(1.0 / 16.0, 0.0, 1.0 / 16.0, 15.0 / 16.0, 14.0 / 16.0, 15.0 / 16.0));
        SurfaceHit chestEast = SmartSurfaceAnchor.snapToBoxes(chest, new Vec3d(3.0, 0.4375, 0.5), List.of());
        assertEquals(new Vec3d(1, 0, 0), chestEast.normal());
        assertEquals(15.0 / 16.0, chestEast.point().x(), 1e-6);

        // Multi-box stair (lower slab + upper back step)
        List<Box3d> stair = List.of(
                new Box3d(0.0, 0.0, 0.0, 1.0, 0.5, 1.0),
                new Box3d(0.0, 0.5, 0.0, 1.0, 1.0, 0.5)
        );
        SurfaceHit stairBack = SmartSurfaceAnchor.snapToBoxes(stair, new Vec3d(0.5, 1.4, -2.0), List.of());
        assertEquals(new Vec3d(0, 0, -1), stairBack.normal());
        assertEquals(0.0, stairBack.point().z(), 1e-6);
        assertTrue(stairBack.point().y() >= 0.5 - 1e-6, "Expected upper stair back step: " + stairBack.point());

        SurfaceHit stairTread = SmartSurfaceAnchor.snapToBoxes(stair, new Vec3d(0.5, 0.9, 2.0), List.of());
        assertEquals(new Vec3d(0, 1, 0), stairTread.normal());
        assertEquals(0.5, stairTread.point().y(), 1e-6);
        assertTrue(stairTread.point().z() >= 0.5 - 1e-6, "Expected exposed lower tread: " + stairTread.point());
        assertNotEquals(new Vec3d(0.5, 0.5, 0.5), stairTread.point());

        SurfaceHit stairRiser = SmartSurfaceAnchor.snapToBoxes(stair, new Vec3d(0.5, 0.25, 2.0), List.of());
        assertEquals(new Vec3d(0, 0, 1), stairRiser.normal());
        assertEquals(1.0, stairRiser.point().z(), 1e-6);
        assertTrue(stairRiser.point().y() <= 0.5 + 1e-6, "Expected lower front riser: " + stairRiser.point());

        // Small button/lever box: [5/16, 0, 5/16]..[11/16, 6/16, 11/16]
        Box3d leverBox = new Box3d(5.0 / 16.0, 0.0, 5.0 / 16.0, 11.0 / 16.0, 6.0 / 16.0, 11.0 / 16.0);
        SurfaceHit leverHit = SmartSurfaceAnchor.snapToBoxes(List.of(leverBox), new Vec3d(2.0, 0.2, 0.5), List.of());
        assertEquals(11.0 / 16.0, leverHit.point().x(), 1e-6);
        assertTrue(leverHit.point().y() >= leverBox.minY() && leverHit.point().y() <= leverBox.maxY());
        assertTrue(leverHit.point().z() >= leverBox.minZ() && leverHit.point().z() <= leverBox.maxZ());
    }

    @Test
    void subGridAlignmentAndCornerKeepOutWork() {
        List<Box3d> cube = List.of(Box3d.UNIT_CUBE);
        // Aim near top-right corner of +Z face (dz = 1.5 dominates dx = 1.0, dy = 1.0)
        SurfaceHit hit = SmartSurfaceAnchor.snapToBoxes(cube, new Vec3d(1.5, 1.5, 2.0), List.of());
        assertEquals(new Vec3d(0, 0, 1), hit.normal());
        assertEquals(1.0, hit.point().z(), 1e-6);
        assertTrue(hit.point().x() >= SmartSurfaceAnchor.CORNER_INSET - 1e-6
                && hit.point().x() <= 1.0 - SmartSurfaceAnchor.CORNER_INSET + 1e-6);
        assertTrue(hit.point().y() >= SmartSurfaceAnchor.CORNER_INSET - 1e-6
                && hit.point().y() <= 1.0 - SmartSurfaceAnchor.CORNER_INSET + 1e-6);
    }

    @Test
    void multiWireFanOutDistributesOnCleanRailsWithoutOverlap() {
        List<Box3d> cube = List.of(Box3d.UNIT_CUBE);
        List<Vec3d> existing = new ArrayList<>();
        // Attach 10 wires to the +Z face — primary rail holds 7, spilling cleanly onto a secondary rail
        for (int i = 0; i < 10; i++) {
            SurfaceHit hit = SmartSurfaceAnchor.snapToBoxes(cube, new Vec3d(0.5, 0.5, 3.0), existing);
            assertEquals(new Vec3d(0, 0, 1), hit.normal());
            assertEquals(1.0, hit.point().z(), 1e-6);
            for (Vec3d prev : existing) {
                assertTrue(hit.point().distanceTo(prev) >= SmartSurfaceAnchor.MIN_LUG_SEPARATION - 1e-6,
                        "Wire " + i + " lug too close to existing lug: " + hit.point() + " vs " + prev);
            }
            existing.add(hit.point());
        }
        long distinctYs = existing.stream().map(v -> Math.rint(v.y() * 16.0)).distinct().count();
        assertTrue(distinctYs >= 2, "Expected overflow onto secondary horizontal rail after primary fills up");
    }

    @Test
    void inferSurfaceNormalRejectsInteriorAnchorsAndMatingFaces() {
        List<Box3d> cube = List.of(Box3d.UNIT_CUBE);
        assertEquals(new Vec3d(1, 0, 0), SmartSurfaceAnchor.inferSurfaceNormal(cube, new Vec3d(1.0, 0.5, 0.5)));
        assertEquals(new Vec3d(0, 1, 0), SmartSurfaceAnchor.inferSurfaceNormal(cube, new Vec3d(0.5, 1.0, 0.5)));
        assertEquals(new Vec3d(0, 0, -1), SmartSurfaceAnchor.inferSurfaceNormal(cube, new Vec3d(0.5, 0.5, 0.0)));
        // Legacy interior center anchor returns null so no floating lug renders inside the block
        assertNull(SmartSurfaceAnchor.inferSurfaceNormal(cube, new Vec3d(0.5, 0.5, 0.5)));

        // Chest side face at x = 15/16
        List<Box3d> chest = List.of(new Box3d(1.0 / 16.0, 0.0, 1.0 / 16.0, 15.0 / 16.0, 14.0 / 16.0, 15.0 / 16.0));
        assertEquals(new Vec3d(1, 0, 0), SmartSurfaceAnchor.inferSurfaceNormal(chest, new Vec3d(15.0 / 16.0, 0.5, 0.5)));

        // Mating interior plane y = 0.5 between two stacked half-boxes must return null
        List<Box3d> stacked = List.of(
                new Box3d(0.0, 0.0, 0.0, 1.0, 0.5, 1.0),
                new Box3d(0.0, 0.5, 0.0, 1.0, 1.0, 1.0)
        );
        assertNull(SmartSurfaceAnchor.inferSurfaceNormal(stacked, new Vec3d(0.5, 0.5, 0.5)));
        // Exposed exterior top face still infers +Y
        assertEquals(new Vec3d(0, 1, 0), SmartSurfaceAnchor.inferSurfaceNormal(stacked, new Vec3d(0.5, 1.0, 0.5)));
    }

    @Test
    void computeNormalExitStubExtrudesBendsAndHandlesShortOrCollinearSpans() {
        Vec3d anchor = new Vec3d(1.0, 0.5, 0.5);
        Vec3d normal = new Vec3d(1.0, 0.0, 0.0);

        // Angled exit: extrudes ~2.5 px along +X before curving toward +Y
        ExitStubPlan bent = SmartSurfaceAnchor.computeNormalExitStub(anchor, normal, new Vec3d(1.5, 2.5, 0.5));
        assertTrue(bent.hasBend());
        assertEquals(1.0 + SmartSurfaceAnchor.NORMAL_EXIT_STUB_LEN, bent.stubCorner().x(), 1e-6);
        assertEquals(0.5, bent.stubCorner().y(), 1e-6);
        assertTrue(bent.bendEnd().y() > 0.5);

        // Collinear straight-out exit skips unnecessary bend
        ExitStubPlan straight = SmartSurfaceAnchor.computeNormalExitStub(anchor, normal, new Vec3d(4.0, 0.5, 0.5));
        assertFalse(straight.hasBend());

        // Very short span (< 0.18 blocks) clamps cleanly without overshooting
        ExitStubPlan shortPlan = SmartSurfaceAnchor.computeNormalExitStub(anchor, normal, new Vec3d(1.08, 0.54, 0.5));
        assertFalse(shortPlan.hasBend());
        assertTrue(shortPlan.stubStart().distanceTo(anchor) < 0.05);
    }
}
