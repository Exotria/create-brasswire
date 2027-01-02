package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.data.BrasswireDataSpecs;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.AutomatonBountySpec;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.FxEmitterPresetSpec;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.ParsedList;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.ShipyardGlueFluidSpec;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.ThrusterFuelSpec;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies Create: Brasswire's NeoForge Data Maps, reloadable datapack JSONs, additive
 * {@code "replace": false} rules, {@code c:} common tag recipe etiquette, and
 * {@code neoforge.mods.toml} optional dependency declarations.
 */
class DataMapsAndEtiquetteTest {

    private static final Path RES_ROOT = Path.of("src/main/resources");

    @Test
    @SuppressWarnings("unchecked")
    void fluidDataMapsExistAndEnforceReplaceFalse() throws Exception {
        for (String name : List.of("thruster_fuels.json", "shipyard_glue_fluids.json")) {
            Path p = RES_ROOT.resolve("data/create_brasswire/data_maps/fluid/" + name);
            assertTrue(Files.exists(p), "Missing NeoForge Data Map: " + p);
            Map<String, Object> obj = (Map<String, Object>) BrasswireDataSpecs.parseRawJson(Files.readString(p));
            assertTrue(obj.containsKey("replace"), name + " must declare explicit replace key");
            assertEquals(Boolean.FALSE, obj.get("replace"), name + " must set replace=false");
            Map<String, Object> values = (Map<String, Object>) obj.get("values");
            assertNotNull(values);
            assertTrue(values.size() >= 2, name + " should populate default fluid values");
        }
    }

    @Test
    void defaultBountiesAndFxPresetsParseCleanlyAndSupportAdditiveMerge() throws Exception {
        Path bountyFile = RES_ROOT.resolve("data/brasswire/bounties/default_bounties.json");
        Path fxFile = RES_ROOT.resolve("data/brasswire/fx_presets/default_presets.json");
        assertTrue(Files.exists(bountyFile));
        assertTrue(Files.exists(fxFile));

        List<String> errors = new ArrayList<>();
        ParsedList<AutomatonBountySpec> bounties = BrasswireDataSpecs.parseBountyJson(Files.readString(bountyFile), errors);
        assertTrue(errors.isEmpty(), "Unexpected bounty parse errors: " + errors);
        assertFalse(bounties.replace());
        assertEquals(6, bounties.entries().size());

        // Modpack additive overlay merges cleanly without wiping defaults
        ParsedList<AutomatonBountySpec> addon = BrasswireDataSpecs.parseBountyJson("""
                {"replace": false, "bounties": [
                  {"id": "pack_custom_1", "tier": 2, "title": "Pack Trial", "target": 42.0, "tolerance": 0.2}
                ]}
                """, errors);
        Map<String, AutomatonBountySpec> merged = BrasswireDataSpecs.mergeById(
                Map.of(), List.of(bounties, addon), AutomatonBountySpec::id);
        assertEquals(7, merged.size());
        assertTrue(merged.containsKey("t1_dynamo_lock"));
        assertTrue(merged.containsKey("pack_custom_1"));

        ParsedList<FxEmitterPresetSpec> presets = BrasswireDataSpecs.parseFxPresetJson(Files.readString(fxFile), errors);
        assertTrue(errors.isEmpty(), "Unexpected FX preset errors: " + errors);
        assertFalse(presets.replace());
        assertTrue(presets.entries().size() >= 5);
    }

    @Test
    void dataSpecBoundsClampInvalidNumbersSafely() {
        ThrusterFuelSpec fuel = new ThrusterFuelSpec(Double.NaN, 999.0, "  ");
        assertEquals(1.0, fuel.thrustMultiplier(), 1e-6);
        assertEquals(50.0, fuel.burnMbPerTick(), 1e-6);
        assertEquals("Fuel", fuel.label());

        ShipyardGlueFluidSpec glue = new ShipyardGlueFluidSpec("honey", 0);
        assertTrue(glue.isHoneyGlue());
        assertEquals(1, glue.mbPerBlock());

        ShipyardGlueFluidSpec fallback = new ShipyardGlueFluidSpec("unknown_goop", 500);
        assertFalse(fallback.isHoneyGlue());
        assertEquals("SUPER", fallback.glueKind());
        assertEquals(250, fallback.mbPerBlock());
    }

    @Test
    void allRecipesAreValidJsonAndUseCommonTagsInsteadOfHardcodedCreateSheets() throws Exception {
        Path recipeDir = RES_ROOT.resolve("data/create_brasswire/recipe");
        List<Path> files;
        try (var stream = Files.walk(recipeDir)) {
            files = stream.filter(p -> p.toString().endsWith(".json")).toList();
        }
        assertTrue(files.size() >= 100, "Expected 100+ recipes");
        for (Path p : files) {
            String raw = Files.readString(p);
            assertDoesNotThrow(() -> BrasswireDataSpecs.parseRawJson(raw), "Invalid JSON in " + p);
            assertFalse(raw.contains("\"item\": \"create:brass_ingot\""), "Use c:ingots/brass in " + p);
            assertFalse(raw.contains("\"item\": \"create:brass_sheet\""), "Use c:plates/brass in " + p);
            assertFalse(raw.contains("\"item\": \"create:iron_sheet\""), "Use c:plates/iron in " + p);
            assertFalse(raw.contains("\"item\": \"create:copper_sheet\""), "Use c:plates/copper in " + p);
        }
    }

    @Test
    void neoforgeModsTomlDeclaresOptionalIntegrationsCleanly() throws Exception {
        Path toml = Path.of("src/main/templates/META-INF/neoforge.mods.toml");
        String content = Files.readString(toml);
        assertTrue(content.contains("modId=\"create\"") && content.contains("type=\"required\""));
        for (String opt : List.of("jade", "jei", "sable", "ae2", "refinedstorage")) {
            assertTrue(content.contains("modId=\"" + opt + "\""), "Missing optional dep entry for " + opt);
        }
        assertTrue(content.contains("type=\"optional\""));
    }
}
