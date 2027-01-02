package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.curve.CurveLutData;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CurveLutTest {

    @Test
    void linearSmoothAndStepInterpolationEvaluateAccurately() {
        CurveLutData linear = new CurveLutData(
                List.of(new CurveLutData.Point(0.0, 0.0), new CurveLutData.Point(0.5, 1.0), new CurveLutData.Point(1.0, 0.0)),
                CurveLutData.Interpolation.LINEAR,
                0.0, 100.0, 0.0, 200.0
        );
        assertEquals(0.0, linear.evaluate(0.0), 1e-6);
        assertEquals(100.0, linear.evaluate(25.0), 1e-6);
        assertEquals(200.0, linear.evaluate(50.0), 1e-6);
        assertEquals(100.0, linear.evaluate(75.0), 1e-6);
        assertEquals(0.0, linear.evaluate(100.0), 1e-6);
        // Out-of-bounds clamps cleanly to endpoints
        assertEquals(0.0, linear.evaluate(-50.0), 1e-6);
        assertEquals(0.0, linear.evaluate(500.0), 1e-6);

        CurveLutData smooth = linear.withInterpolation(CurveLutData.Interpolation.SMOOTH);
        // At t=0.5 of first segment (in=25), smoothstep(0.5) = 0.5 -> 100; at t=0.25 (in=12.5), 3*(0.25^2)-2*(0.25^3) = 0.15625
        assertEquals(100.0, smooth.evaluate(25.0), 1e-6);
        assertEquals(200.0 * 0.15625, smooth.evaluate(12.5), 1e-6);

        CurveLutData step = linear.withInterpolation(CurveLutData.Interpolation.STEP);
        assertEquals(0.0, step.evaluate(25.0), 1e-6);
        assertEquals(200.0, step.evaluate(75.0), 1e-6);
    }

    @Test
    void pointEditingEnforcesBoundsOrderAndMinMaxCount() {
        CurveLutData lut = CurveLutData.createDefault();
        assertTrue(lut.isDefault());
        assertEquals(2, lut.points().size());

        // Cannot remove endpoints
        assertEquals(2, lut.withRemovedPoint(0).points().size());
        assertEquals(2, lut.withRemovedPoint(1).points().size());

        // Add interior points up to MAX_POINTS (8)
        CurveLutData edited = lut.withAddedPoint(0.5, 0.8);
        assertFalse(edited.isDefault());
        assertEquals(3, edited.points().size());
        assertEquals(0.8, edited.evaluateNormalized(0.5), 1e-6);

        // Endpoints stay pinned at x=0 and x=1 even when dragged horizontally
        CurveLutData movedEnd = edited.withMovedPoint(0, 0.4, 0.25);
        assertEquals(0.0, movedEnd.points().get(0).x(), 1e-6);
        assertEquals(0.25, movedEnd.points().get(0).y(), 1e-6);

        // Interior point cannot cross neighbors
        CurveLutData clampedMid = edited.withMovedPoint(1, 0.999, 0.6);
        assertTrue(clampedMid.points().get(1).x() < 1.0);
        assertEquals(0.6, clampedMid.points().get(1).y(), 1e-6);

        // Remove interior point works
        assertEquals(2, edited.withRemovedPoint(1).points().size());

        // NaN/Infinity inputs sanitize cleanly
        assertTrue(Double.isFinite(edited.evaluate(Double.NaN)));
        assertTrue(Double.isFinite(edited.evaluate(Double.POSITIVE_INFINITY)));
    }

    @Test
    void catalogRegistersCurveLutAsTierTwo() {
        var entry = ChipCatalog.byIdOrNull("chip:curve_lut");
        assertNotNull(entry);
        assertEquals(ChipTier.TIER_2, entry.tier());
        assertEquals("curve_lut", entry.slotKindId());
    }
}
