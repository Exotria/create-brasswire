package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.logistics.NetworkSnapshotCache;
import com.exotria.createbrasswire.core.logistics.NetworkStockLinkLogic;
import com.exotria.createbrasswire.core.logistics.NetworkStockLinkLogic.EvaluatedOutputs;
import com.exotria.createbrasswire.core.logistics.NetworkStockLinkLogic.LinkVisualState;
import com.exotria.createbrasswire.core.logistics.StockNetworkKey;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot.StockQueryResult;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class NetworkStockLinkTest {

    @Test
    void snapshotMergesDuplicatesSaturatesAndSupportsZeroStockCraftables() {
        StockNetworkSnapshot snap = new StockNetworkSnapshot.Builder("create_logistics", "Main Base", true)
                .add("minecraft:iron_ingot", Set.of("c:ingots", "#c:ingots/iron"), 40, false, false)
                .add("minecraft:iron_ingot", Set.of("c:ingots/iron", "c:metal"), 24, true, false)
                .add("create:brass_ingot", Set.of("c:ingots", "c:ingots/brass"), 0, true, true)
                .add("minecraft:oak_planks", Set.of("minecraft:planks"), Long.MAX_VALUE - 5, false, false)
                .add("minecraft:spruce_planks", Set.of("minecraft:planks"), 100, false, false)
                .add("minecraft:air", Set.of(), 0, false, false)
                .build();

        assertTrue(snap.online());
        assertEquals(Long.MAX_VALUE, snap.totalItems());
        assertEquals(4, snap.entries().size());

        StockQueryResult iron = snap.query(MatchSpec.ofItem("minecraft:iron_ingot"));
        assertEquals(64L, iron.inStock());
        assertTrue(iron.craftable());
        assertFalse(iron.crafting());

        StockQueryResult brass = snap.query(MatchSpec.ofItem("create:brass_ingot"));
        assertEquals(0L, brass.inStock());
        assertTrue(brass.craftable());
        assertTrue(brass.crafting());

        StockQueryResult ingots = snap.query(MatchSpec.ofTag("c:ingots"));
        assertEquals(64L, ingots.inStock());
        assertTrue(ingots.craftable());
        assertTrue(ingots.crafting());

        StockQueryResult planks = snap.query(MatchSpec.ofTag("#minecraft:planks"));
        assertEquals(Long.MAX_VALUE, planks.inStock());
        assertFalse(planks.craftable());

        assertEquals(StockQueryResult.EMPTY, StockNetworkSnapshot.OFFLINE.query(MatchSpec.ofItem("minecraft:iron_ingot")));
    }

    @Test
    void singlePassManifestEvaluationHandlesMixedItemsOverlappingTagsEmptyAndDuplicates() {
        StockNetworkSnapshot snap = new StockNetworkSnapshot.Builder("ae2", "ME Drive", true)
                .add("minecraft:oak_planks", Set.of("minecraft:planks", "custom:light_wood"), 12, false, false)
                .add("minecraft:spruce_planks", Set.of("minecraft:planks"), 20, true, false)
                .add("minecraft:iron_ingot", Set.of("c:ingots"), 50, false, true)
                .add("create:cogwheel", Set.of("create:kinetics"), 8, true, false)
                .build();

        List<MatchSpec> manifest = List.of(
                MatchSpec.ofItem("create:cogwheel", 16),
                MatchSpec.ofTag("minecraft:planks", 32),
                MatchSpec.ofTag("custom:light_wood", 4),
                MatchSpec.EMPTY,
                MatchSpec.ofItem("minecraft:iron_ingot", 10),
                MatchSpec.ofTag("minecraft:planks", 8),
                MatchSpec.ofItem("minecraft:diamond", 1)
        );

        List<StockQueryResult> results = snap.evaluateManifestSinglePass(manifest);
        assertEquals(manifest.size(), results.size());

        assertEquals(new StockQueryResult(8, true, false), results.get(0));
        assertEquals(new StockQueryResult(32, true, false), results.get(1));
        assertEquals(new StockQueryResult(12, false, false), results.get(2));
        assertEquals(StockQueryResult.EMPTY, results.get(3));
        assertEquals(new StockQueryResult(50, false, true), results.get(4));
        assertEquals(new StockQueryResult(32, true, false), results.get(5));
        assertEquals(StockQueryResult.EMPTY, results.get(6));

        List<StockQueryResult> offline = StockNetworkSnapshot.OFFLINE.evaluateManifestSinglePass(manifest);
        assertEquals(manifest.size(), offline.size());
        for (StockQueryResult r : offline) {
            assertEquals(StockQueryResult.EMPTY, r);
        }
    }

    @Test
    void queryPrecedenceVisualStatesAndSanitization() {
        assertNotNull(WireValue.EMPTY_ITEM_FILTER.spec());
        assertNotNull(WireValue.EMPTY_TARGET.ref());
        MatchSpec filterSpec = MatchSpec.ofItem("create:brass_sheet");
        assertEquals(filterSpec, NetworkStockLinkLogic.parseWireQuery(
                WireValue.ofItemFilter(filterSpec), WireValue.ofString("#minecraft:planks")));
        assertEquals(MatchSpec.ofTag("minecraft:logs"), NetworkStockLinkLogic.parseWireQuery(
                WireValue.ofString("#minecraft:logs"), WireValue.ofString("minecraft:stone")));
        assertEquals(MatchSpec.ofItem("minecraft:stone"), NetworkStockLinkLogic.parseWireQuery(
                WireValue.EMPTY_ITEM_FILTER, WireValue.ofString("minecraft:stone")));
        assertEquals(MatchSpec.EMPTY, NetworkStockLinkLogic.parseWireQuery(
                WireValue.ZERO, WireValue.EMPTY_STRING));

        assertEquals(MatchSpec.ofItem("minecraft:iron_ingot"), NetworkStockLinkLogic.resolveEffectiveQuery(
                MatchSpec.ofItem("minecraft:iron_ingot"), MatchSpec.ofItem("minecraft:gold_ingot")));
        assertEquals(MatchSpec.ofItem("minecraft:gold_ingot"), NetworkStockLinkLogic.resolveEffectiveQuery(
                MatchSpec.EMPTY, MatchSpec.ofItem("minecraft:gold_ingot")));

        StockNetworkSnapshot snap = new StockNetworkSnapshot.Builder("item_handler", "Vault", true)
                .add("minecraft:iron_ingot", Set.of("c:ingots"), 10, false, false)
                .add("minecraft:gold_ingot", Set.of("c:ingots"), 0, true, true)
                .build();

        EvaluatedOutputs unlinked = NetworkStockLinkLogic.evaluate(null, MatchSpec.ofItem("minecraft:iron_ingot"));
        assertEquals(LinkVisualState.UNLINKED, unlinked.visualState());
        assertFalse(unlinked.online());

        EvaluatedOutputs noQuery = NetworkStockLinkLogic.evaluate(snap, MatchSpec.EMPTY);
        assertEquals(LinkVisualState.ONLINE, noQuery.visualState());
        assertEquals(10L, noQuery.totalItems());

        EvaluatedOutputs inStock = NetworkStockLinkLogic.evaluate(snap, MatchSpec.ofItem("minecraft:iron_ingot"));
        assertEquals(LinkVisualState.IN_STOCK, inStock.visualState());
        assertEquals(10L, inStock.inStock());

        EvaluatedOutputs crafting = NetworkStockLinkLogic.evaluate(snap, MatchSpec.ofItem("minecraft:gold_ingot"));
        assertEquals(LinkVisualState.CRAFTING, crafting.visualState());
        assertTrue(crafting.craftable());
        assertTrue(crafting.crafting());

        String longLabel = "A".repeat(80);
        assertEquals(NetworkStockLinkLogic.MAX_LABEL_LENGTH, NetworkStockLinkLogic.sanitizeLabel(longLabel).length());
        assertEquals(MatchSpec.ofTag("minecraft:planks", 8),
                NetworkStockLinkLogic.parseFallbackFilter("  #minecraft:planks x8  "));
    }

    @Test
    void sharedSnapshotCacheDeduplicatesMultipleLinksPerTtlWindow() {
        NetworkSnapshotCache<Object, Object> cache = new NetworkSnapshotCache<>(20);
        StockNetworkKey key1 = new StockNetworkKey("CREATE_LOGISTICS", "abc-123");
        StockNetworkKey key2 = new StockNetworkKey("create_logistics", "abc-123");
        assertEquals(key1, key2);
        assertEquals(key1.hashCode(), key2.hashCode());

        AtomicInteger loads = new AtomicInteger();
        StockNetworkSnapshot first = (StockNetworkSnapshot) cache.getOrCompute(key1, 100L, () -> {
            loads.incrementAndGet();
            return new StockNetworkSnapshot.Builder("create_logistics", "Main", true)
                    .add("minecraft:iron_ingot", Set.of(), 5, false, false).build();
        });
        StockNetworkSnapshot second = (StockNetworkSnapshot) cache.getOrCompute(key2, 119L, () -> {
            loads.incrementAndGet();
            return StockNetworkSnapshot.OFFLINE;
        });

        assertSame(first, second);
        assertEquals(1, loads.get());

        cache.invalidate(key1);
        cache.getOrCompute(key2, 119L, () -> {
            loads.incrementAndGet();
            return first;
        });
        assertEquals(2, loads.get());

        assertEquals(1, cache.evictExpired(139L));
        assertEquals(0, cache.size());
    }

    @Test
    void modelBoundsAreWithinSixteenAndBlockstateCoversAll48Variants() throws Exception {
        Path modelPath = Path.of("src/main/resources/assets/create_brasswire/models/block/network_stock_link_unlinked.json");
        assertTrue(Files.isRegularFile(modelPath), "Base model must exist");
        String modelJson = Files.readString(modelPath);
        Matcher m = Pattern.compile("\"(?:from|to)\"\\s*:\\s*\\[\\s*(-?[0-9.]+)\\s*,\\s*(-?[0-9.]+)\\s*,\\s*(-?[0-9.]+)\\s*]")
                .matcher(modelJson);
        int count = 0;
        while (m.find()) {
            count++;
            for (int g = 1; g <= 3; g++) {
                double v = Double.parseDouble(m.group(g));
                assertTrue(v >= 0.0 && v <= 16.0, "Model coordinate out of [0..16]: " + v);
            }
        }
        assertTrue(count >= 8, "Expected at least 4 elements (8 from/to arrays)");

        Path bsPath = Path.of("src/main/resources/assets/create_brasswire/blockstates/network_stock_link.json");
        assertTrue(Files.isRegularFile(bsPath), "Blockstate must exist");
        String bsJson = Files.readString(bsPath);
        int variantCount = 0;
        for (String ls : List.of("unlinked", "online", "in_stock", "crafting")) {
            for (String face : List.of("floor", "ceiling", "wall")) {
                for (String facing : List.of("north", "east", "south", "west")) {
                    String key = "\"face=" + face + ",facing=" + facing + ",link_state=" + ls + "\"";
                    assertTrue(bsJson.contains(key), "Missing blockstate variant: " + key);
                    variantCount++;
                }
            }
        }
        assertEquals(48, variantCount);
    }
}
