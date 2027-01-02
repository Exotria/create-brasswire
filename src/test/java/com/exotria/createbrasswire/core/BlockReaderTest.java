package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.foreign.BlockReaderLogic;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.DiscoveredField;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.FieldSegment;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.IndexSegment;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.LengthSegment;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.PathSegment;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipCategory;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BlockReaderTest {

    @Test
    void parseNbtPathHandlesKeysNestedListsLengthAndMalformedInputs() {
        assertEquals(List.of(), BlockReaderLogic.parseNbtPath(""));
        assertEquals(List.of(), BlockReaderLogic.parseNbtPath("nbt:"));
        assertEquals(List.of(), BlockReaderLogic.parseNbtPath("nbt:Items[abc].id"));
        assertEquals(List.of(), BlockReaderLogic.parseNbtPath("nbt:Items[-1].id"));
        assertEquals(List.of(), BlockReaderLogic.parseNbtPath("nbt:Items[0"));

        List<PathSegment> simple = BlockReaderLogic.parseNbtPath("nbt:BurnTime");
        assertEquals(List.of(new FieldSegment("BurnTime")), simple);

        List<PathSegment> nested = BlockReaderLogic.parseNbtPath("nbt:Items[2].count");
        assertEquals(List.of(
                new FieldSegment("Items"),
                new IndexSegment(2),
                new FieldSegment("count")
        ), nested);

        List<PathSegment> lenSeg = BlockReaderLogic.parseNbtPath("Items.length");
        assertEquals(List.of(new FieldSegment("Items"), new LengthSegment()), lenSeg);

        List<PathSegment> deep = BlockReaderLogic.parseNbtPath("a.b.c.d.e.f.g.h.i.j");
        assertEquals(BlockReaderLogic.MAX_PATH_DEPTH, deep.size());
    }

    @Test
    void sanitizationAndAnyNbtGuardPreventUnnecessarySerialization() {
        assertEquals("", BlockReaderLogic.sanitizeFieldPath("   "));
        assertEquals("", BlockReaderLogic.sanitizeFieldPath("state:  "));
        assertEquals("", BlockReaderLogic.sanitizeFieldPath("nbt: "));
        assertEquals("state:facing", BlockReaderLogic.sanitizeFieldPath("STATE:facing"));
        assertEquals("nbt:BurnTime", BlockReaderLogic.sanitizeFieldPath("BurnTime"));
        assertEquals("nbt:Items[0].id", BlockReaderLogic.sanitizeFieldPath("NBT:Items[0].id"));

        assertTrue(BlockReaderLogic.isStatePath("state:powered"));
        assertFalse(BlockReaderLogic.isNbtPath("state:powered"));
        assertTrue(BlockReaderLogic.isNbtPath("nbt:Items[0].count"));

        assertFalse(BlockReaderLogic.anyNbtPathConfigured(List.of("", "state:facing", "state:lit")));
        assertTrue(BlockReaderLogic.anyNbtPathConfigured(List.of("state:facing", "nbt:BurnTime")));
        assertFalse(BlockReaderLogic.anyNbtPathConfigured(List.of("nbt:   ")));
    }

    @Test
    void pollClampingPresetsSlotIndexAndDurabilityRatio() {
        assertEquals(BlockReaderLogic.DEFAULT_POLL_INTERVAL_TICKS, BlockReaderLogic.clampPollInterval(0));
        assertEquals(BlockReaderLogic.MIN_POLL_INTERVAL_TICKS, BlockReaderLogic.clampPollInterval(1));
        assertEquals(BlockReaderLogic.MAX_POLL_INTERVAL_TICKS, BlockReaderLogic.clampPollInterval(200));

        assertEquals(10, BlockReaderLogic.nextPollPreset(4));
        assertEquals(20, BlockReaderLogic.nextPollPreset(10));
        assertEquals(4, BlockReaderLogic.nextPollPreset(20));

        assertEquals(-1, BlockReaderLogic.clampSlotIndex(0, 0));
        assertEquals(0, BlockReaderLogic.clampSlotIndex(-5, 27));
        assertEquals(2, BlockReaderLogic.clampSlotIndex(2.9, 27));
        assertEquals(26, BlockReaderLogic.clampSlotIndex(99, 27));
        assertEquals(0, BlockReaderLogic.clampSlotIndex(Double.NaN, 27));

        assertEquals(0.0, BlockReaderLogic.computeDurabilityRatio(true, 100, 0), 1e-9);
        assertEquals(1.0, BlockReaderLogic.computeDurabilityRatio(false, 0, 0), 1e-9);
        assertEquals(0.75, BlockReaderLogic.computeDurabilityRatio(false, 100, 25), 1e-9);
        assertEquals(0.0, BlockReaderLogic.computeDurabilityRatio(false, 100, 150), 1e-9);
    }

    @Test
    void stateValueParsingFieldFilteringAndCatalogEntry() {
        assertEquals(WireValue.ONE, BlockReaderLogic.parseStatePropertyValue("true"));
        assertEquals(WireValue.ZERO, BlockReaderLogic.parseStatePropertyValue("FALSE"));
        assertEquals(WireValue.ofNumber(15), BlockReaderLogic.parseStatePropertyValue("15"));
        assertEquals(WireValue.ofString("north"), BlockReaderLogic.parseStatePropertyValue("north"));

        List<DiscoveredField> fields = List.of(
                new DiscoveredField("state:facing", "north", false),
                new DiscoveredField("state:power", "12", true),
                new DiscoveredField("nbt:BurnTime", "340", true),
                new DiscoveredField("nbt:Items[0].id", "minecraft:coal", false)
        );
        assertEquals(4, BlockReaderLogic.filterFields(fields, "").size());
        assertEquals(1, BlockReaderLogic.filterFields(fields, "burn").size());
        assertEquals(1, BlockReaderLogic.filterFields(fields, "coal").size());
        assertEquals(2, BlockReaderLogic.filterFields(fields, "state:").size());

        ChipCatalogEntry entry = ChipCatalog.byIdOrNull("chip:block_reader");
        assertNotNull(entry);
        assertEquals(ChipTier.TIER_3, entry.tier());
        assertEquals(ChipCategory.BRIDGES_SENSORS, entry.category());
        assertEquals("block_reader_active", entry.spriteKey());
    }
}
