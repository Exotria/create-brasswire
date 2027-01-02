package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.LabelPlateIcon;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipCategory;
import com.exotria.createbrasswire.core.tool.ChipMagazineMath;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ChipCatalogAndMagazineTest {

    @Test
    void everyGateAndSurfaceChipIsCatalogedWithValidTierAndHiResSprite() throws IOException {
        Path chipDir = Path.of("src/main/resources/assets/create_brasswire/textures/block/chip");
        assertTrue(Files.isDirectory(chipDir), "chip texture directory must exist");

        for (WireGateOp op : GateRegistry.all()) {
            String entryId = "gate:" + op.id();
            ChipCatalogEntry entry = ChipCatalog.byIdOrNull(entryId);
            assertNotNull(entry, "Gate missing from ChipCatalog: " + op.id());
            assertTrue(entry.isGateOp());
            assertEquals(op.id(), entry.gateId());
        }

        assertTrue(ChipCatalog.all().size() >= GateRegistry.all().size() + 11);

        for (ChipCatalogEntry entry : ChipCatalog.all()) {
            assertNotNull(entry.tier());
            assertNotNull(entry.category());
            assertNotEquals(ChipCategory.ALL, entry.category());
            Path sprite = chipDir.resolve(entry.spriteKey() + ".png");
            assertTrue(Files.isRegularFile(sprite), "Missing browser sprite for " + entry.id() + ": " + sprite);
            BufferedImage img = ImageIO.read(sprite.toFile());
            assertNotNull(img);
            assertTrue(img.getWidth() >= 32 && img.getHeight() >= 32,
                    "Expected >= 32x32 sprite for " + entry.id());
        }
    }

    @Test
    void blankChipSubstrateAssetsExistAt32x32WithModelsAndRecipes() throws IOException {
        Path texDir = Path.of("src/main/resources/assets/create_brasswire/textures/item");
        Path modelDir = Path.of("src/main/resources/assets/create_brasswire/models/item");
        Path recipeDir = Path.of("src/main/resources/data/create_brasswire/recipe");

        for (ChipTier tier : ChipTier.values()) {
            Path png = texDir.resolve(tier.itemId() + ".png");
            assertTrue(Files.isRegularFile(png), "Missing blank chip texture: " + png);
            BufferedImage img = ImageIO.read(png.toFile());
            assertNotNull(img);
            assertEquals(32, img.getWidth());
            assertEquals(32, img.getHeight());

            assertTrue(Files.isRegularFile(modelDir.resolve(tier.itemId() + ".json")),
                    "Missing blank chip model: " + tier.itemId());
            assertTrue(Files.isRegularFile(recipeDir.resolve(tier.itemId() + ".json")),
                    "Missing blank chip recipe: " + tier.itemId());
        }
    }

    @Test
    void tierMappingFollowsThreeTierProgressionLadder() {
        // Tier 1: basic gates, wave generator, rule/fault/rate gates, core controls, redstone bridge
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate("add"));
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate("and"));
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate("remap"));
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate("wave_generator"));
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate("conditional_rule"));
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate("fault_latch"));
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForGate("rate_eta"));
        assertEquals(ChipTier.TIER_1, ChipCatalog.getOrDefault("chip:constant").tier());
        assertEquals(ChipTier.TIER_1, ChipCatalog.getOrDefault("chip:button").tier());
        assertEquals(ChipTier.TIER_1, ChipCatalog.getOrDefault("chip:indicator").tier());
        assertEquals(ChipTier.TIER_1, ChipCatalog.getOrDefault("chip:label_plate").tier());
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForDedicatedBlock("redstone_bridge"));

        // Tier 2: stateful control gates, 3D orientation transforms, FX emitter, bridges & sensors
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForGate("pid_controller"));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForGate("smoother"));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForGate("drift_blocker"));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForGate("timer_oscillator"));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForGate("quat_angle_delta"));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForDedicatedBlock("fx_emitter"));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForDedicatedBlock("wire_display_target"));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForDedicatedBlock("wire_logistics_bridge"));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForDedicatedBlock("sable_vehicle_sensor"));

        // Unified 3x3 panel mixing: Redstone Bridge, FX Emitter, and Vehicle Sensor share wire_gate boards
        ChipCatalogEntry rsEntry = ChipCatalog.getOrDefault("block:redstone_bridge");
        ChipCatalogEntry fxEntry = ChipCatalog.getOrDefault("block:fx_emitter");
        ChipCatalogEntry vsEntry = ChipCatalog.getOrDefault("block:sable_vehicle_sensor");
        assertTrue(rsEntry.isWireGateBoardChip());
        assertEquals("redstone_bridge", rsEntry.slotKindId());
        assertTrue(fxEntry.isWireGateBoardChip());
        assertEquals("fx_emitter", fxEntry.slotKindId());
        assertTrue(vsEntry.isWireGateBoardChip());
        assertEquals("sable_vehicle_sensor", vsEntry.slotKindId());
        assertEquals(ChipTier.TIER_1, ChipCatalog.tierForWireGateSlot("redstone_bridge", ""));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("fx_emitter", ""));
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("sable_vehicle_sensor", ""));

        // Tier 3: Formula Gate ("E2-Lite")
        assertEquals(ChipTier.TIER_3, ChipCatalog.tierForGate("formula"));
    }

    @Test
    void catalogSearchAndCategoryFilteringWork() {
        List<ChipCatalogEntry> pidMatches = ChipCatalog.filter(ChipCategory.TIMING_CONTROL, "pid");
        assertEquals(1, pidMatches.size());
        assertEquals("gate:pid_controller", pidMatches.get(0).id());

        List<ChipCatalogEntry> t3Matches = ChipCatalog.filter(ChipCategory.ALL, "T3 formula");
        assertEquals(1, t3Matches.size());
        assertEquals("gate:formula", t3Matches.get(0).id());
        assertEquals(ChipTier.TIER_3, t3Matches.get(0).tier());

        List<ChipCatalogEntry> bridges = ChipCatalog.filter(ChipCategory.BRIDGES_SENSORS, "stock");
        assertEquals(2, bridges.size());
        assertTrue(bridges.stream().anyMatch(e -> "block:wire_logistics_bridge".equals(e.id())));
        assertTrue(bridges.stream().anyMatch(e -> "chip:manifest_chip".equals(e.id())));
    }

    @Test
    void smartReclaimPolicySeparatesStatelessDefaultsFromConfiguredChips() {
        // Gates: stateless by default; stateful if labeled or has inline constant overrides
        assertFalse(ChipStatePolicy.isGateStateful("and", "", Map.of()));
        assertFalse(ChipStatePolicy.isGateStateful("pid_controller", "", Map.of()));
        assertTrue(ChipStatePolicy.isGateStateful("and", "Reactor Gate", Map.of()));
        assertTrue(ChipStatePolicy.isGateStateful("formula", "", Map.of("Expr", WireValue.ofString("A + B * 2"))));

        // Constants: stateless if all zero and unlabeled
        assertFalse(ChipStatePolicy.isConstantStateful("", List.of(WireValue.ZERO, WireValue.ZERO)));
        assertTrue(ChipStatePolicy.isConstantStateful("", List.of(WireValue.ofNumber(42.0), WireValue.ZERO)));
        assertTrue(ChipStatePolicy.isConstantStateful("Cruise Alt", List.of(WireValue.ZERO)));

        // Buttons: stateless if default momentary 10t (0/1, crimson) and unlabeled
        assertFalse(ChipStatePolicy.isButtonStateful("", false, 10, 1.0, 0.0, 0xE11D48));
        assertTrue(ChipStatePolicy.isButtonStateful("", true, 10, 1.0, 0.0, 0xE11D48));
        assertTrue(ChipStatePolicy.isButtonStateful("", false, 20, 1.0, 0.0, 0xE11D48));
        assertTrue(ChipStatePolicy.isButtonStateful("SCRAM", false, 10, 1.0, 0.0, 0xE11D48));

        // Indicators & Label Plates
        assertFalse(ChipStatePolicy.isIndicatorStateful(""));
        assertTrue(ChipStatePolicy.isIndicatorStateful("Alarm"));
        assertFalse(ChipStatePolicy.isLabelPlateStateful("", LabelPlateIcon.TEXT.id(), LabelPlateIcon.DEFAULT_COLOR_RGB));
        assertTrue(ChipStatePolicy.isLabelPlateStateful("Engine 1", LabelPlateIcon.TEXT.id(), LabelPlateIcon.DEFAULT_COLOR_RGB));
        assertTrue(ChipStatePolicy.isLabelPlateStateful("", LabelPlateIcon.WARNING.id(), LabelPlateIcon.DEFAULT_COLOR_RGB));

        // Redstone Bridge, FX Emitter & Vehicle Sensor
        assertFalse(ChipStatePolicy.isRedstoneBridgeStateful(
                "", true, false, true,
                com.exotria.createbrasswire.core.analog.RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK,
                com.exotria.createbrasswire.core.analog.RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK,
                true, true));
        assertTrue(ChipStatePolicy.isRedstoneBridgeStateful(
                "", true, true, true,
                com.exotria.createbrasswire.core.analog.RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK,
                com.exotria.createbrasswire.core.analog.RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK,
                true, true));
        assertTrue(ChipStatePolicy.isRedstoneBridgeStateful(
                "Throttle", true, false, true,
                com.exotria.createbrasswire.core.analog.RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK,
                com.exotria.createbrasswire.core.analog.RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK,
                true, true));

        assertFalse(ChipStatePolicy.isFxEmitterStateful(
                "",
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode.PARTICLES,
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_PARTICLE_ID,
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_PARTICLE_RGB,
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_RATE_HZ,
                false));
        assertTrue(ChipStatePolicy.isFxEmitterStateful(
                "",
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode.TESLA_ARC,
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_PARTICLE_ID,
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_PARTICLE_RGB,
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_RATE_HZ,
                false));
        assertTrue(ChipStatePolicy.isFxEmitterStateful(
                "",
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode.PARTICLES,
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_PARTICLE_ID,
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_PARTICLE_RGB,
                com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_RATE_HZ,
                true));

        assertFalse(ChipStatePolicy.isVehicleSensorStateful("", true));
        assertTrue(ChipStatePolicy.isVehicleSensorStateful("", false));
        assertTrue(ChipStatePolicy.isVehicleSensorStateful("Bridge Gyro", true));
    }

    @Test
    void magazineSlotsAndFavoritesCyclingBehaveCleanly() {
        assertEquals(0, ChipMagazineMath.tierSlotStart(ChipTier.TIER_1));
        assertEquals(3, ChipMagazineMath.tierSlotEndExclusive(ChipTier.TIER_1));
        assertEquals(3, ChipMagazineMath.tierSlotStart(ChipTier.TIER_2));
        assertEquals(6, ChipMagazineMath.tierSlotStart(ChipTier.TIER_3));
        assertTrue(ChipMagazineMath.isOverflowSlot(9));
        assertTrue(ChipMagazineMath.isOverflowSlot(11));
        assertFalse(ChipMagazineMath.isOverflowSlot(8));
        assertFalse(ChipMagazineMath.isOverflowSlot(12));

        List<String> sanitized = ChipMagazineMath.sanitizeFavorites(List.of("gate:add", "bogus:id", "gate:add", "chip:button"));
        assertEquals(List.of("gate:add", "chip:button"), sanitized);

        // Cycling through favorites wraps in both directions
        assertEquals("chip:button", ChipMagazineMath.cycleFavorite(sanitized, "gate:add", 1));
        assertEquals("gate:add", ChipMagazineMath.cycleFavorite(sanitized, "chip:button", 1));
        assertEquals("chip:button", ChipMagazineMath.cycleFavorite(sanitized, "gate:add", -1));
        // If current isn't in favorites, +1 jumps to first, -1 jumps to last
        assertEquals("gate:add", ChipMagazineMath.cycleFavorite(sanitized, "gate:formula", 1));
        assertEquals("chip:button", ChipMagazineMath.cycleFavorite(sanitized, "gate:formula", -1));

        // Toggling adds & removes, never leaving empty
        List<String> toggled = ChipMagazineMath.toggleFavorite(List.of("gate:add"), "gate:add");
        assertEquals(List.of("gate:add"), toggled);
        List<String> added = ChipMagazineMath.toggleFavorite(List.of("gate:add"), "gate:formula");
        assertEquals(List.of("gate:add", "gate:formula"), added);
        List<String> removed = ChipMagazineMath.toggleFavorite(added, "gate:formula");
        assertEquals(List.of("gate:add"), removed);
    }

    @Test
    void catalogAndFavoritesSortByTierThenAlphabetical() {
        List<ChipCatalogEntry> all = ChipCatalog.all();
        for (int i = 1; i < all.size(); i++) {
            ChipCatalogEntry prev = all.get(i - 1);
            ChipCatalogEntry cur = all.get(i);
            int tierCmp = Integer.compare(prev.tier().ordinal(), cur.tier().ordinal());
            assertTrue(tierCmp <= 0, "Catalog tier order broken between " + prev.id() + " and " + cur.id());
            if (tierCmp == 0) {
                int nameCmp = prev.displayName().compareToIgnoreCase(cur.displayName());
                assertTrue(nameCmp <= 0,
                        "Catalog A-Z order broken inside " + prev.tier() + " between " + prev.displayName() + " and " + cur.displayName());
            }
        }

        // Tier filtering narrows strictly to matching tier
        List<ChipCatalogEntry> onlyT3 = ChipCatalog.filter(ChipCategory.ALL, ChipTier.TIER_3, "");
        assertFalse(onlyT3.isEmpty());
        assertTrue(onlyT3.stream().allMatch(e -> e.tier() == ChipTier.TIER_3));

        // Unsorted mixed-tier favorites get sorted Tier -> A-Z automatically
        List<String> sortedFavs = ChipMagazineMath.sanitizeFavorites(List.of(
                "gate:formula",          // T3
                "chip:button",           // T1 Wire Button
                "gate:pid_controller",   // T2 PID Controller
                "gate:add",              // T1 Add
                "block:fx_emitter"       // T2 FX Emitter Chip
        ));
        assertEquals(List.of(
                "gate:add",
                "chip:button",
                "block:fx_emitter",
                "gate:pid_controller",
                "gate:formula"
        ), sortedFavs);
    }
}
