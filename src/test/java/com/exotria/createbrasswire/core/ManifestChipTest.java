package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.logistics.CompiledManifestData;
import com.exotria.createbrasswire.core.logistics.CompiledManifestData.ManifestRow;
import com.exotria.createbrasswire.core.logistics.CreateBridgeLogic;
import com.exotria.createbrasswire.core.logistics.ManifestLogic;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.EvaluationResult;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.IngredientRequirement;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.RecipeLookup;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.RecipeStep;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.RowStatus;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.TreeNode;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipCategory;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.MatchSpec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ManifestChipTest {

    @Test
    void compiledManifestMergesDuplicatesClampsCapsAndInteroperatesWithRequesterParser() {
        List<ManifestRow> raw = new ArrayList<>();
        raw.add(new ManifestRow(MatchSpec.ofItem("minecraft:iron_ingot", 99), 12));
        raw.add(new ManifestRow(MatchSpec.ofItem("minecraft:iron_ingot"), 20));
        raw.add(new ManifestRow(MatchSpec.EMPTY, 5));
        raw.add(new ManifestRow(MatchSpec.ofTag("#minecraft:planks"), 16));
        for (int i = 0; i < 40; i++) {
            raw.add(new ManifestRow(MatchSpec.ofItem("minecraft:item_" + i), 1));
        }

        CompiledManifestData compiled = CompiledManifestData.compile("  Airship Hull  ", raw);
        assertEquals("Airship Hull", compiled.title());
        assertEquals(CompiledManifestData.MAX_ROWS, compiled.rowCount());
        assertEquals(MatchSpec.ofItem("minecraft:iron_ingot"), compiled.rows().get(0).spec());
        assertEquals(32, compiled.rows().get(0).targetCount());
        assertEquals(MatchSpec.ofTag("minecraft:planks"), compiled.rows().get(1).spec());

        String req = compiled.toRequesterManifestString();
        List<CreateBridgeLogic.ManifestEntry> parsed = CreateBridgeLogic.parseManifest(req);
        assertEquals(CreateBridgeLogic.MAX_MANIFEST_ENTRIES, parsed.size());
        assertEquals("minecraft:iron_ingot", parsed.get(0).spec().id());
        assertEquals(32, parsed.get(0).count());
        assertTrue(parsed.get(1).spec().isTag());
        assertEquals("minecraft:planks", parsed.get(1).spec().id());
    }

    @Test
    void breakdownTreeDecomposeCollapsePinDepthGuardAndCompile() {
        RecipeLookup recipes = id -> switch (id) {
            case "minecraft:ladder" -> new RecipeStep(3, List.of(
                    new IngredientRequirement(MatchSpec.ofItem("minecraft:stick"), 7, List.of())
            ));
            case "minecraft:stick" -> new RecipeStep(4, List.of(
                    new IngredientRequirement(MatchSpec.ofTag("minecraft:planks"), 2,
                            List.of("minecraft:oak_planks", "minecraft:spruce_planks"))
            ));
            case "minecraft:oak_planks" -> new RecipeStep(4, List.of(
                    new IngredientRequirement(MatchSpec.ofItem("minecraft:oak_log"), 1, List.of())
            ));
            case "minecraft:loop_a" -> new RecipeStep(1, List.of(
                    new IngredientRequirement(MatchSpec.ofItem("minecraft:loop_a"), 1, List.of())
            ));
            default -> null;
        };

        // 5 ladders need ceil(5/3)=2 crafts -> 14 sticks; 14 sticks need ceil(14/4)=4 crafts -> 8 #planks
        List<TreeNode> roots = ManifestLogic.createRootsFromRows(
                List.of(new ManifestRow(MatchSpec.ofItem("minecraft:ladder"), 5)),
                tag -> List.of()
        );
        roots = ManifestLogic.decomposeOrCollapse(roots, roots.get(0).nodeId(), recipes);
        List<TreeNode> vis1 = ManifestLogic.flattenVisible(roots);
        assertEquals(2, vis1.size());
        assertEquals("minecraft:stick", vis1.get(1).spec().id());
        assertEquals(14, vis1.get(1).requiredCount());

        // Collapse sticks back to ladders
        roots = ManifestLogic.decomposeOrCollapse(roots, roots.get(0).nodeId(), recipes);
        assertEquals(1, ManifestLogic.flattenVisible(roots).size());

        // Expand ladders -> sticks -> #planks
        roots = ManifestLogic.decomposeOrCollapse(roots, roots.get(0).nodeId(), recipes);
        TreeNode stickNode = ManifestLogic.flattenVisible(roots).get(1);
        roots = ManifestLogic.decomposeOrCollapse(roots, stickNode.nodeId(), recipes);
        TreeNode planksNode = ManifestLogic.flattenVisible(roots).get(2);
        assertTrue(planksNode.spec().isTag());
        assertEquals(8, planksNode.requiredCount());

        // Pin #planks -> oak_planks, then cycle -> spruce_planks, then explicit oak_planks
        roots = ManifestLogic.pinTagNode(roots, planksNode.nodeId(), null);
        assertEquals("minecraft:oak_planks", ManifestLogic.flattenVisible(roots).get(2).spec().id());
        roots = ManifestLogic.pinTagNode(roots, planksNode.nodeId(), null);
        assertEquals("minecraft:spruce_planks", ManifestLogic.flattenVisible(roots).get(2).spec().id());
        roots = ManifestLogic.pinTagNode(roots, planksNode.nodeId(), "minecraft:oak_planks");
        assertEquals("minecraft:oak_planks", ManifestLogic.flattenVisible(roots).get(2).spec().id());

        // Append extra oak_planks root to verify duplicate leaf merge on compile
        roots = ManifestLogic.appendRoot(roots, MatchSpec.ofItem("minecraft:oak_planks"), 4, List.of());
        CompiledManifestData compiled = ManifestLogic.compileTree("Ladders", roots);
        assertEquals(1, compiled.rowCount());
        assertEquals("minecraft:oak_planks", compiled.rows().get(0).spec().id());
        assertEquals(12, compiled.rows().get(0).targetCount());

        // Cyclic recipe stops strictly at MAX_TREE_DEPTH
        List<TreeNode> cycleRoots = ManifestLogic.createRootsFromRows(
                List.of(new ManifestRow(MatchSpec.ofItem("minecraft:loop_a"), 1)),
                tag -> List.of()
        );
        for (int i = 0; i < ManifestLogic.MAX_TREE_DEPTH + 3; i++) {
            List<TreeNode> visible = ManifestLogic.flattenVisible(cycleRoots);
            TreeNode deepest = visible.get(visible.size() - 1);
            cycleRoots = ManifestLogic.decomposeOrCollapse(cycleRoots, deepest.nodeId(), recipes);
        }
        int maxDepth = ManifestLogic.flattenVisible(cycleRoots).stream().mapToInt(TreeNode::depth).max().orElse(0);
        assertEquals(ManifestLogic.MAX_TREE_DEPTH, maxDepth);
    }

    @Test
    void evaluateCompiledComputesWeightedProgressDeficitsAndFeedRoundTrip() {
        CompiledManifestData manifest = CompiledManifestData.compile("Refit", List.of(
                new ManifestRow(MatchSpec.ofItem("minecraft:iron_ingot"), 20),
                new ManifestRow(MatchSpec.ofTag("minecraft:planks"), 10),
                new ManifestRow(MatchSpec.ofItem("create:brass_sheet"), 10)
        ));

        StockNetworkSnapshot snap = new StockNetworkSnapshot.Builder("create_logistics", "Base", true)
                .add("minecraft:iron_ingot", Set.of("c:ingots"), 25, false, false) // capped at 20
                .add("minecraft:oak_planks", Set.of("minecraft:planks"), 4, true, false)
                .add("minecraft:spruce_planks", Set.of("minecraft:planks"), 2, false, true) // total 6
                .build();

        EvaluationResult res = ManifestLogic.evaluateCompiled(manifest, snap);
        // Weighted: (20 + 6 + 0) / 40 = 0.65
        assertEquals(0.65, res.progress(), 1e-9);
        assertFalse(res.complete());
        assertEquals(1, res.completedRows());
        assertEquals(3, res.totalRows());
        assertEquals(14, res.missingTotalCount());
        assertEquals(MatchSpec.ofTag("minecraft:planks", 4), res.firstMissing());
        assertEquals("#minecraft:planks=4;create:brass_sheet=10", res.missingManifestString());

        List<RowStatus> roundTrip = ManifestLogic.parseStructuredFeed(res.structuredFeed());
        assertEquals(3, roundTrip.size());
        assertEquals(res.rows().get(0), roundTrip.get(0));
        assertEquals(res.rows().get(1), roundTrip.get(1));
        assertEquals(res.rows().get(2), roundTrip.get(2));
        assertTrue(roundTrip.get(1).craftable());
        assertTrue(roundTrip.get(1).crafting());

        EvaluationResult offline = ManifestLogic.evaluateCompiled(manifest, null);
        assertEquals(0.0, offline.progress(), 1e-9);
        assertFalse(offline.complete());
        assertEquals(40, offline.missingTotalCount());

        StockNetworkSnapshot fullSnap = new StockNetworkSnapshot.Builder("item_handler", "Chest", true)
                .add("minecraft:iron_ingot", Set.of(), 20, false, false)
                .add("minecraft:oak_planks", Set.of("minecraft:planks"), 10, false, false)
                .add("create:brass_sheet", Set.of(), 10, false, false)
                .build();
        EvaluationResult done = ManifestLogic.evaluateCompiled(manifest, fullSnap);
        assertEquals(1.0, done.progress(), 1e-9);
        assertTrue(done.complete());
        assertEquals(0, done.missingTotalCount());
        assertTrue(done.firstMissing().isEmpty());
        assertEquals("", done.missingManifestString());
    }

    @Test
    void manifestChipIsCatalogedAtTier2BridgesSensors() {
        ChipCatalogEntry entry = ChipCatalog.byIdOrNull("chip:manifest_chip");
        assertNotNull(entry);
        assertEquals(ChipTier.TIER_2, entry.tier());
        assertEquals(ChipCategory.BRIDGES_SENSORS, entry.category());
        assertEquals("manifest_ready", entry.spriteKey());
    }
}
