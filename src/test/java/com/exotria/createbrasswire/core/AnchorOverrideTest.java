package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.AnchorOverrideSpec;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec.AnchorPoint;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec.BlockAnchorOverride;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec.LookupTable;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec.RailAxis;
import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor;
import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor.SurfaceHit;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AnchorOverrideTest {

    private static List<BlockAnchorOverride> loadBuiltinSpecs() throws Exception {
        List<BlockAnchorOverride> all = new ArrayList<>();
        for (String name : List.of("create_machines.json", "vanilla_blocks.json")) {
            Path p = Path.of("src/main/resources/data/brasswire/anchors/" + name);
            assertTrue(Files.isRegularFile(p), "Missing built-in anchor file: " + p);
            String raw = Files.readString(p);
            List<String> errors = new ArrayList<>();
            List<BlockAnchorOverride> parsed = AnchorOverrideSpec.parseJsonString(raw, errors);
            assertTrue(errors.isEmpty(), name + " had parse errors: " + errors);
            assertFalse(parsed.isEmpty(), name + " parsed zero entries");
            all.addAll(parsed);
        }
        return all;
    }

    @Test
    void builtinAnchorJsonFilesAreValidAndWellFormed() throws Exception {
        List<BlockAnchorOverride> specs = loadBuiltinSpecs();
        assertTrue(specs.size() >= 10);
        for (BlockAnchorOverride spec : specs) {
            assertTrue(spec.blockId().contains(":"), "Invalid block id: " + spec.blockId());
            assertFalse(spec.anchors().isEmpty(), spec.blockId() + " has no anchors");
            for (AnchorPoint a : spec.anchors()) {
                assertTrue(a.offset().x() >= 0.0 && a.offset().x() <= 1.0);
                assertTrue(a.offset().y() >= 0.0 && a.offset().y() <= 1.0);
                assertTrue(a.offset().z() >= 0.0 && a.offset().z() <= 1.0);
                assertEquals(1.0, a.normal().length(), 1e-6);
            }
        }
    }

    @Test
    void schematicannonAlwaysPinsToStaticBasePlateAndInfersNormals() throws Exception {
        LookupTable table = LookupTable.fromList(loadBuiltinSpecs());
        Vec3d[] targets = {
                new Vec3d(0.5, 2.5, 0.5),  // Above (never barrel top!)
                new Vec3d(3.0, 0.9, 0.5),  // East
                new Vec3d(-2.0, 0.8, 0.5), // West
                new Vec3d(0.5, 0.7, 3.0),  // South
                new Vec3d(0.5, 0.6, -2.0)  // North
        };
        for (Vec3d target : targets) {
            SurfaceHit hit = table.resolveAnchor("create:schematicannon", Map.of(), target, List.of());
            assertNotNull(hit);
            assertEquals(0.1875, hit.point().y(), 1e-6, "Expected static base plate height for target " + target);
            Vec3d inferred = table.inferNormal("create:schematicannon", Map.of(), hit.point());
            assertEquals(hit.normal(), inferred);
        }

        // Fan-out across the south base rail stays separated with zero overlap
        List<Vec3d> existing = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            SurfaceHit hit = table.resolveAnchor("create:schematicannon", Map.of(), new Vec3d(0.5, 0.3, 3.0), existing);
            assertNotNull(hit);
            assertEquals(0.1875, hit.point().y(), 1e-6);
            for (Vec3d prev : existing) {
                assertTrue(hit.point().distanceTo(prev) >= SmartSurfaceAnchor.MIN_LUG_SEPARATION - 1e-6);
            }
            existing.add(hit.point());
            assertEquals(hit.normal(), table.inferNormal("create:schematicannon", Map.of(), hit.point()));
        }
    }

    @Test
    void mechanicalArmMatchesCeilingPropertyConditionally() throws Exception {
        LookupTable table = LookupTable.fromList(loadBuiltinSpecs());
        SurfaceHit floor = table.resolveAnchor("create:mechanical_arm", Map.of("ceiling", "false"),
                new Vec3d(2.0, 0.5, 0.5), List.of());
        SurfaceHit ceil = table.resolveAnchor("create:mechanical_arm", Map.of("ceiling", "true"),
                new Vec3d(2.0, 0.5, 0.5), List.of());
        assertNotNull(floor);
        assertNotNull(ceil);
        assertEquals(0.125, floor.point().y(), 1e-6);
        assertEquals(0.875, ceil.point().y(), 1e-6);
    }

    @Test
    void rotateWithPropertyRotatesOffsetNormalAndRailAxisAcrossFacings() throws Exception {
        AnchorPoint base = new AnchorPoint(new Vec3d(0.5, 0.5, 1.0), new Vec3d(0.0, 0.0, 1.0), RailAxis.X, 0.25);
        BlockAnchorOverride spec = new BlockAnchorOverride("example:machine", 0, "facing", Map.of(), List.of(base));

        // North (0 steps): unchanged
        AnchorPoint n = spec.resolvedAnchors(Map.of("facing", "north")).get(0);
        assertEquals(new Vec3d(0.5, 0.5, 1.0), n.offset());
        assertEquals(new Vec3d(0.0, 0.0, 1.0), n.normal());
        assertEquals(RailAxis.X, n.railAxis());

        // East (1 CW step): (dx=0, dz=0.5) -> (-0.5, 0) => x=0.0, z=0.5; normal=(-1,0,0); rail=Z
        AnchorPoint e = spec.resolvedAnchors(Map.of("facing", "east")).get(0);
        assertEquals(0.0, e.offset().x(), 1e-6);
        assertEquals(0.5, e.offset().z(), 1e-6);
        assertEquals(-1.0, e.normal().x(), 1e-6);
        assertEquals(0.0, e.normal().z(), 1e-6);
        assertEquals(RailAxis.Z, e.railAxis());

        // South (2 CW steps): (0.5, 0.5, 0.0), normal=(0,0,-1), rail=X
        AnchorPoint s = spec.resolvedAnchors(Map.of("facing", "south")).get(0);
        assertEquals(0.5, s.offset().x(), 1e-6);
        assertEquals(0.0, s.offset().z(), 1e-6);
        assertEquals(0.0, s.normal().x(), 1e-6);
        assertEquals(-1.0, s.normal().z(), 1e-6);
        assertEquals(RailAxis.X, s.railAxis());

        // West (3 CW steps): (1.0, 0.5, 0.5), normal=(1,0,0), rail=Z
        AnchorPoint w = spec.resolvedAnchors(Map.of("facing", "west")).get(0);
        assertEquals(1.0, w.offset().x(), 1e-6);
        assertEquals(0.5, w.offset().z(), 1e-6);
        assertEquals(1.0, w.normal().x(), 1e-6);
        assertEquals(0.0, w.normal().z(), 1e-6);
        assertEquals(RailAxis.Z, w.railAxis());
    }

    @Test
    void specificityAndPriorityPrecedenceAndMalformedJsonSafety() throws Exception {
        List<BlockAnchorOverride> specs = new ArrayList<>(loadBuiltinSpecs());
        // Higher priority generic override replaces built-in schematicannon rule
        specs.add(new BlockAnchorOverride("create:schematicannon", 50, "", Map.of(),
                List.of(new AnchorPoint(new Vec3d(0.5, 0.25, 1.0), new Vec3d(0, 0, 1), RailAxis.NONE, 0.0))));
        // More specific "when" override wins over higher-priority generic rule
        specs.add(new BlockAnchorOverride("create:schematicannon", 1, "", Map.of("custom", "true"),
                List.of(new AnchorPoint(new Vec3d(0.5, 0.375, 1.0), new Vec3d(0, 0, 1), RailAxis.NONE, 0.0))));

        LookupTable reloaded = LookupTable.fromList(specs);
        SurfaceHit generic = reloaded.resolveAnchor("create:schematicannon", Map.of(), new Vec3d(0.5, 0.5, 2.0), List.of());
        SurfaceHit specific = reloaded.resolveAnchor("create:schematicannon", Map.of("custom", "true"), new Vec3d(0.5, 0.5, 2.0), List.of());
        assertEquals(0.25, generic.point().y(), 1e-6);
        assertEquals(0.375, specific.point().y(), 1e-6);

        // Single-entry shorthand + malformed JSON resilience
        List<String> okErrors = new ArrayList<>();
        List<BlockAnchorOverride> shorthand = AnchorOverrideSpec.parseJsonString(
                "{\"block\":\"minecraft:chest\",\"anchors\":[{\"offset\":[0.5,0.5,0.9375],\"normal\":[0,0,1]}]}",
                okErrors
        );
        assertTrue(okErrors.isEmpty());
        assertEquals(1, shorthand.size());

        List<String> badErrors = new ArrayList<>();
        assertTrue(AnchorOverrideSpec.parseJsonString("{\"anchors\":[]}", badErrors).isEmpty());
        assertFalse(badErrors.isEmpty());

        List<String> badErrors2 = new ArrayList<>();
        assertTrue(AnchorOverrideSpec.parseJsonString("{\"block\":\"minecraft:bell\",\"anchors\":[]}", badErrors2).isEmpty());
        assertFalse(badErrors2.isEmpty());
    }

    @Test
    void chestOverrideClearsLatchWithFanOutAndTopLid() throws Exception {
        LookupTable table = LookupTable.fromList(loadBuiltinSpecs());
        // Wire coming straight from north (-Z) lands on front lower rail y=0.25, z=0.0625 (below latch)
        SurfaceHit first = table.resolveAnchor("minecraft:chest", Map.of("facing", "north"),
                new Vec3d(0.5, 0.5, -2.5), List.of());
        assertNotNull(first);
        assertEquals(0.25, first.point().y(), 1e-6);
        assertEquals(0.0625, first.point().z(), 1e-6);
        assertEquals(-1.0, first.normal().z(), 1e-6);

        // Second wire on same front face fans horizontally by 2/16 (0.125) on X rail
        SurfaceHit second = table.resolveAnchor("minecraft:chest", Map.of("facing", "north"),
                new Vec3d(0.5, 0.5, -2.5), List.of(first.point()));
        assertNotNull(second);
        assertEquals(0.25, second.point().y(), 1e-6);
        assertEquals(0.0625, second.point().z(), 1e-6);
        assertEquals(0.125, Math.abs(second.point().x() - first.point().x()), 1e-6);

        // Wire coming from above snaps to the top lid rail y=0.875
        SurfaceHit top = table.resolveAnchor("minecraft:chest", Map.of("facing", "north"),
                new Vec3d(0.5, 3.0, 0.5), List.of());
        assertNotNull(top);
        assertEquals(0.875, top.point().y(), 1e-6);
        assertEquals(1.0, top.normal().y(), 1e-6);
    }
}
