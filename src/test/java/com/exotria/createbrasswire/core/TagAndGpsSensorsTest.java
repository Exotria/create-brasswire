package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.sensor.GpsNavigationMath;
import com.exotria.createbrasswire.core.sensor.GpsNavigationMath.NavSolution;
import com.exotria.createbrasswire.core.sensor.ResonanceTagRegistry;
import com.exotria.createbrasswire.core.sensor.ResonanceTagRegistry.QueryResult;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TagAndGpsSensorsTest {

    @AfterEach
    void cleanupRegistry() {
        ResonanceTagRegistry.clearAll();
    }

    @Test
    void resonanceTagRegistryMatchesByNameColorRadiusAndExcludesSelf() {
        String dim = "minecraft:overworld";
        NodeAddr dockA = NodeAddr.of(new GridPos(10, 64, 0), 0);
        NodeAddr dockB = NodeAddr.of(new GridPos(4, 64, 0), 1);
        NodeAddr other = NodeAddr.of(new GridPos(2, 64, 0), 2);
        NodeAddr sensor = NodeAddr.of(new GridPos(0, 64, 0), 0);

        ResonanceTagRegistry.registerOrUpdate(dim, dockA, "DOCK_BAY", 1, new Vec3d(10.5, 64.5, 0.5));
        ResonanceTagRegistry.registerOrUpdate(dim, dockB, "dock_bay", 2, new Vec3d(4.5, 64.5, 0.5));
        ResonanceTagRegistry.registerOrUpdate(dim, other, "ELEVATOR", 2, new Vec3d(2.5, 64.5, 0.5));

        // Any color, name "DOCK_BAY" within 12m -> matches both, picks closer dockB (4m)
        QueryResult both = ResonanceTagRegistry.queryNearest(dim, sensor, new Vec3d(0.5, 64.5, 0.5), "DOCK_BAY", -1, 12.0);
        assertTrue(both.detected());
        assertEquals(2, both.matchCount());
        assertEquals(4.0, both.closestDistance(), 1e-4);

        // Name "DOCK_BAY" + color 1 -> matches only dockA (10m)
        QueryResult cyanOnly = ResonanceTagRegistry.queryNearest(dim, sensor, new Vec3d(0.5, 64.5, 0.5), "DOCK_BAY", 1, 12.0);
        assertTrue(cyanOnly.detected());
        assertEquals(1, cyanOnly.matchCount());
        assertEquals(10.0, cyanOnly.closestDistance(), 1e-4);

        // Radius 3m excludes both docks
        QueryResult tooFar = ResonanceTagRegistry.queryNearest(dim, sensor, new Vec3d(0.5, 64.5, 0.5), "DOCK_BAY", -1, 3.0);
        assertFalse(tooFar.detected());

        // Color-only wildcard (blank name, color 2) matches dockB + other -> nearest is other (2m)
        QueryResult greenAny = ResonanceTagRegistry.queryNearest(dim, sensor, new Vec3d(0.5, 64.5, 0.5), "", 2, 12.0);
        assertTrue(greenAny.detected());
        assertEquals(2, greenAny.matchCount());
        assertEquals(2.0, greenAny.closestDistance(), 1e-4);

        // Unregister removes tag immediately
        ResonanceTagRegistry.unregister(dim, dockB);
        QueryResult afterRemove = ResonanceTagRegistry.queryNearest(dim, sensor, new Vec3d(0.5, 64.5, 0.5), "DOCK_BAY", -1, 12.0);
        assertEquals(1, afterRemove.matchCount());
        assertEquals(10.0, afterRemove.closestDistance(), 1e-4);
    }

    @Test
    void gpsNavigationMathComputesCompassBearingAndUnitDirection() {
        Vec3d origin = new Vec3d(0, 64, 0);

        NavSolution north = GpsNavigationMath.solve(origin, new Vec3d(0, 64, -10), true);
        assertTrue(north.valid());
        assertEquals(0.0, north.headingDeg(), 1e-3);
        assertEquals(10.0, north.distance(), 1e-4);
        assertEquals(-1.0, north.unitDirection().z(), 1e-4);

        NavSolution east = GpsNavigationMath.solve(origin, new Vec3d(10, 64, 0), true);
        assertEquals(90.0, east.headingDeg(), 1e-3);

        NavSolution south = GpsNavigationMath.solve(origin, new Vec3d(0, 64, 10), true);
        assertEquals(180.0, south.headingDeg(), 1e-3);

        NavSolution west = GpsNavigationMath.solve(origin, new Vec3d(-10, 64, 0), true);
        assertEquals(270.0, west.headingDeg(), 1e-3);

        assertFalse(GpsNavigationMath.solve(origin, Vec3d.ZERO, false).valid());
    }

    @Test
    void tagAndGpsChipsRegisteredInChipCatalog() {
        assertEquals(ChipTier.TIER_1, ChipCatalog.byIdOrNull("chip:resonance_tag").tier());
        assertEquals(ChipTier.TIER_2, ChipCatalog.byIdOrNull("chip:tag_sensor").tier());
        assertEquals(ChipTier.TIER_1, ChipCatalog.byIdOrNull("chip:gps_compass").tier());
    }
}
