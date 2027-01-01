package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.CircuitDuplicatorMath;
import com.exotria.createbrasswire.core.tool.MassInspectionMath;
import com.exotria.createbrasswire.core.tool.ToolgunRulerMath;
import com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolgunUtilitiesTest {

    @Test
    void utilitySubModesParseAndCycleCleanly() {
        assertEquals(9, ToolgunUtilitySubMode.ordered().size());
        assertEquals(ToolgunUtilitySubMode.TRACE, ToolgunUtilitySubMode.byNameOrDefault("trace"));
        assertEquals(ToolgunUtilitySubMode.TIDY, ToolgunUtilitySubMode.byNameOrDefault("tidy"));
        assertEquals(ToolgunUtilitySubMode.CONCEAL, ToolgunUtilitySubMode.byNameOrDefault("conceal"));
        assertEquals(ToolgunUtilitySubMode.COPY_PASTE, ToolgunUtilitySubMode.byNameOrDefault("copy_paste"));
        assertEquals(ToolgunUtilitySubMode.DUPLICATOR, ToolgunUtilitySubMode.byNameOrDefault("duplicator"));
        assertEquals(ToolgunUtilitySubMode.LABEL_TOOL, ToolgunUtilitySubMode.byNameOrDefault("LABEL_TOOL"));
        assertEquals(ToolgunUtilitySubMode.RULER, ToolgunUtilitySubMode.byNameOrDefault("ruler"));
        assertEquals(ToolgunUtilitySubMode.MASS_INSPECTOR, ToolgunUtilitySubMode.byNameOrDefault("mass_inspector"));
        assertEquals(ToolgunUtilitySubMode.LINKER, ToolgunUtilitySubMode.byNameOrDefault("linker"));
        assertEquals(ToolgunUtilitySubMode.TRACE, ToolgunUtilitySubMode.byNameOrDefault("unknown_v99"));
        assertEquals(ToolgunUtilitySubMode.TRACE, ToolgunUtilitySubMode.byNameOrDefault(null));

        assertEquals(ToolgunUtilitySubMode.TIDY, ToolgunUtilitySubMode.TRACE.step(1));
        assertEquals(ToolgunUtilitySubMode.CONCEAL, ToolgunUtilitySubMode.TIDY.step(1));
        assertEquals(ToolgunUtilitySubMode.COPY_PASTE, ToolgunUtilitySubMode.CONCEAL.step(1));
        assertEquals(ToolgunUtilitySubMode.DUPLICATOR, ToolgunUtilitySubMode.COPY_PASTE.step(1));
        assertEquals(ToolgunUtilitySubMode.LABEL_TOOL, ToolgunUtilitySubMode.DUPLICATOR.step(1));
        assertEquals(ToolgunUtilitySubMode.RULER, ToolgunUtilitySubMode.LABEL_TOOL.step(1));
        assertEquals(ToolgunUtilitySubMode.MASS_INSPECTOR, ToolgunUtilitySubMode.RULER.step(1));
        assertEquals(ToolgunUtilitySubMode.LINKER, ToolgunUtilitySubMode.MASS_INSPECTOR.step(1));
        assertEquals(ToolgunUtilitySubMode.TRACE, ToolgunUtilitySubMode.LINKER.step(1));
        assertEquals(ToolgunUtilitySubMode.LINKER, ToolgunUtilitySubMode.TRACE.step(-1));
    }

    @Test
    void rulerMeasuresCardinalsDiagonalsVerticalAndZeroSafely() {
        // South (+Z) -> yaw 0, pitch 0
        var south = ToolgunRulerMath.measure(new Vec3d(0, 0, 0), new Vec3d(0, 0, 10));
        assertEquals(10.0, south.distance(), 1e-6);
        assertEquals(0.0, south.yawDeg(), 1e-6);
        assertEquals(0.0, south.pitchDeg(), 1e-6);

        // East (+X) -> yaw -90, pitch 0
        var east = ToolgunRulerMath.measure(new Vec3d(1, 2, 3), new Vec3d(6, 2, 3));
        assertEquals(5.0, east.distance(), 1e-6);
        assertEquals(-90.0, east.yawDeg(), 1e-6);
        assertEquals(0.0, east.pitchDeg(), 1e-6);

        // Straight up (+Y) -> pitch -90
        var up = ToolgunRulerMath.measure(new Vec3d(0, 0, 0), new Vec3d(0, 4, 0));
        assertEquals(4.0, up.distance(), 1e-6);
        assertEquals(-90.0, up.pitchDeg(), 1e-6);

        // 3-4-5 right triangle in XZ plane + vertical check
        var diag = ToolgunRulerMath.measure(new Vec3d(0, 0, 0), new Vec3d(3, 4, 0));
        assertEquals(5.0, diag.distance(), 1e-6);
        assertEquals(3.0, diag.horizontalDistance(), 1e-6);
        assertEquals(new Vec3d(3, 4, 0), diag.delta());

        // Zero-length & NaN sanitization
        var zero = ToolgunRulerMath.measure(new Vec3d(Double.NaN, 1, 2), new Vec3d(0, 1, 2));
        assertEquals(0.0, zero.distance(), 1e-6);
        assertEquals(0.0, zero.pitchDeg(), 1e-6);
        assertEquals(0.0, zero.yawDeg(), 1e-6);
    }

    @Test
    void circuitDuplicatorAggregatesTiersAndKeepsOnlyInternalJumpers() {
        var cost = CircuitDuplicatorMath.computeCost(
                List.of(ChipTier.TIER_1, ChipTier.TIER_1, ChipTier.TIER_2, ChipTier.TIER_3),
                3
        );
        assertEquals(4, cost.totalSlots());
        assertEquals(2, cost.tier1Count());
        assertEquals(1, cost.tier2Count());
        assertEquals(1, cost.tier3Count());
        assertEquals(3, cost.internalJumperCount());
        assertEquals("T1:2 T2:1 T3:1", cost.formatCompact());

        Map<String, WireConnection> mixed = new LinkedHashMap<>();
        // Internal jumper from occupied slot 1 -> valid
        mixed.put("A", new WireConnection(GridPos.ZERO, 1, "Out", 0xD97706,
                com.exotria.createbrasswire.core.port.WireLinkMode.LOCAL_RELATIVE, "", null));
        // External wire from another block -> stripped
        mixed.put("B", new WireConnection(new GridPos(1, 0, 0), 0, "Out", 0xD97706,
                com.exotria.createbrasswire.core.port.WireLinkMode.LOCAL_RELATIVE, "", null));
        // Internal jumper referencing an unoccupied slot 7 -> stripped
        mixed.put("C", new WireConnection(GridPos.ZERO, 7, "Out", 0xD97706,
                com.exotria.createbrasswire.core.port.WireLinkMode.LOCAL_RELATIVE, "", null));

        int occupiedMask = (1 << 1) | (1 << 4);
        Map<String, WireConnection> kept = CircuitDuplicatorMath.filterInternalJumpers(mixed, occupiedMask, 9);
        assertEquals(1, kept.size());
        assertTrue(kept.containsKey("A"));
        assertFalse(kept.containsKey("B"));
        assertFalse(kept.containsKey("C"));
    }

    @Test
    void massInspectorComputesWeightedCenterOfMassAndInertia() {
        // Two blocks: 1000kg at x=0 and 3000kg at x=4 -> CoM at x = (0 + 12000)/4000 = 3.0
        var estimate = MassInspectionMath.fromSamples(
                List.of(
                        new MassInspectionMath.BlockSample(new Vec3d(0.0, 0.0, 0.0), 1000.0),
                        new MassInspectionMath.BlockSample(new Vec3d(4.0, 0.0, 0.0), 3000.0)
                ),
                new Vec3d(5.0, 1.0, 1.0)
        );
        assertTrue(estimate.exactSampled());
        assertEquals(2, estimate.blockCount());
        assertEquals(4000.0, estimate.totalMassKg(), 1e-6);
        assertEquals(3.0, estimate.centerOfMassLocal().x(), 1e-6);
        assertEquals(0.0, estimate.centerOfMassLocal().y(), 1e-6);
        assertTrue(estimate.inertiaDiagonal().y() > estimate.inertiaDiagonal().x());

        var fallback = MassInspectionMath.fromBoundsFallback(new Vec3d(2, 3, 4), new Vec3d(4, 2, 6), 1000.0);
        assertFalse(fallback.exactSampled());
        assertEquals(48000.0, fallback.totalMassKg(), 1e-6);
        assertEquals(new Vec3d(2, 3, 4), fallback.centerOfMassLocal());
        assertTrue(fallback.inertiaDiagonal().x() > 0 && fallback.inertiaDiagonal().y() > 0 && fallback.inertiaDiagonal().z() > 0);
    }
}
