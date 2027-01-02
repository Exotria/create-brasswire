package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.spline.SplineTrackData;
import com.exotria.createbrasswire.core.spline.SplineTrackMath;
import com.exotria.createbrasswire.core.spline.SplineTrackMath.SampleResult;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SplineTrackTest {

    @Test
    void constantSpeedArcLengthNormalizesUnevenWaypoints() {
        // Segment 0 is 1 block long, Segment 1 is 9 blocks long -> total length = 10.0 along +Z
        SplineTrackData data = new SplineTrackData(
                List.of(
                        new Vec3d(0, 0, 0),
                        new Vec3d(0, 0, 1),
                        new Vec3d(0, 0, 10)
                ),
                0.0, // straight line for exact analytical length check
                false,
                false,
                SplineTrackData.RibbonStyle.PHOSPHOR_LASER,
                SplineTrackData.DEFAULT_COLOR_RGB,
                SplineTrackData.DEFAULT_RIBBON_WIDTH,
                false
        );

        SampleResult mid = SplineTrackMath.evaluate(data, 0.5, -1.0, null);
        assertEquals(10.0, mid.totalLength(), 1e-4);
        assertEquals(5.0, mid.localOffset().z(), 0.05, "t=0.5 must land at half arc length (z=5), not midpoint index");
        assertEquals(1.0, mid.tangent().z(), 1e-4);
        assertEquals(0.0, mid.yawDeg(), 1e-3);
        assertEquals(0.0, mid.pitchDeg(), 1e-3);
    }

    @Test
    void catmullRomPassesThroughEndpointsAndSmoothlyCurves() {
        SplineTrackData data = SplineTrackData.createDefault();
        SampleResult start = SplineTrackMath.evaluate(data, 0.0, -1.0, null);
        SampleResult end = SplineTrackMath.evaluate(data, 1.0, -1.0, null);
        SampleResult mid = SplineTrackMath.evaluate(data, 0.5, -1.0, null);

        assertEquals(0.0, start.localOffset().z(), 1e-4);
        assertEquals(1.0, start.localOffset().y(), 1e-4);
        assertEquals(4.0, end.localOffset().z(), 1e-4);
        assertEquals(1.0, end.localOffset().y(), 1e-4);
        assertEquals(2.5, mid.localOffset().y(), 0.05);
        assertTrue(mid.totalLength() > 4.0, "Arched curve length must exceed straight chord 4.0");
    }

    @Test
    void closedLoopWrapsContinuouslyAtT0AndT1() {
        SplineTrackData loop = new SplineTrackData(
                List.of(
                        new Vec3d(0, 0, 0),
                        new Vec3d(4, 0, 0),
                        new Vec3d(4, 0, 4),
                        new Vec3d(0, 0, 4)
                ),
                0.5,
                true,
                true,
                SplineTrackData.RibbonStyle.GLOWING_RIBBON,
                0xF2B84B,
                0.10f,
                false
        );

        SampleResult at0 = SplineTrackMath.evaluate(loop, 0.0, -1.0, null);
        SampleResult at1 = SplineTrackMath.evaluate(loop, 1.0, -1.0, null);
        SampleResult atWrap = SplineTrackMath.evaluate(loop, 1.25, -1.0, null);
        SampleResult atQuarter = SplineTrackMath.evaluate(loop, 0.25, -1.0, null);

        assertEquals(at0.localOffset().x(), at1.localOffset().x(), 1e-4);
        assertEquals(at0.localOffset().z(), at1.localOffset().z(), 1e-4);
        assertEquals(atQuarter.localOffset().x(), atWrap.localOffset().x(), 1e-4);
        assertEquals(atQuarter.localOffset().z(), atWrap.localOffset().z(), 1e-4);
        assertTrue(at0.totalLength() > 16.0, "Closed smooth square loop should exceed perimeter 16");
    }

    @Test
    void waypointMutationReplacesDefaultDemoOnFirstUserLinkAndCapsAt16() {
        SplineTrackData data = SplineTrackData.createDefault();
        assertTrue(data.usingDefaultDemo());

        SplineTrackData afterFirst = data.appendWaypoint(new Vec3d(1, 2, 3));
        assertFalse(afterFirst.usingDefaultDemo());
        assertEquals(1, afterFirst.waypoints().size());
        assertEquals(new Vec3d(1, 2, 3), afterFirst.waypoints().get(0));

        SplineTrackData cur = afterFirst;
        for (int i = 0; i < 20; i++) {
            cur = cur.appendWaypoint(new Vec3d(i, 0, 0));
        }
        assertEquals(SplineTrackData.MAX_WAYPOINTS, cur.waypoints().size());

        SplineTrackData moved = cur.moveWaypoint(1, -1);
        assertEquals(cur.waypoints().get(1), moved.waypoints().get(0));
        assertEquals(cur.waypoints().get(0), moved.waypoints().get(1));
    }

    @Test
    void pitchAndYawMatchMinecraftOrientationConventions() {
        assertEquals(0.0, SplineTrackMath.computeYawDeg(new Vec3d(0, 0, 1)), 1e-4);
        assertEquals(-90.0, SplineTrackMath.computeYawDeg(new Vec3d(1, 0, 0)), 1e-4);
        assertEquals(90.0, SplineTrackMath.computeYawDeg(new Vec3d(-1, 0, 0)), 1e-4);
        assertEquals(-90.0, SplineTrackMath.computePitchDeg(new Vec3d(0, 1, 0)), 1e-4);
        assertEquals(90.0, SplineTrackMath.computePitchDeg(new Vec3d(0, -1, 0)), 1e-4);
    }
}
