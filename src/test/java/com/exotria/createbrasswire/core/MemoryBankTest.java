package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.memory.MemoryBankLogic;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class MemoryBankTest {

    @Test
    void clipboardTableRoundTripsNumbersStringsAndVectors() {
        Map<Integer, WireValue> cells = new TreeMap<>();
        cells.put(0, WireValue.ofNumber(42.5));
        cells.put(1, WireValue.ofString("Welcome home Exo!"));
        cells.put(5, WireValue.ofVector(new Vec3d(10.0, 64.5, -12.25)));
        cells.put(63, WireValue.ofNumber(-7.0));

        String serialized = MemoryBankLogic.formatClipboardTable(cells, 64);
        Map<Integer, WireValue> parsed = MemoryBankLogic.parseClipboardTable(serialized, 64);

        assertEquals(4, parsed.size());
        assertEquals(42.5, parsed.get(0).asNumber(), 1e-6);
        assertEquals("Welcome home Exo!", parsed.get(1).asString());
        assertEquals(PortType.VECTOR, parsed.get(5).type());
        assertEquals(64.5, parsed.get(5).asVector().y(), 1e-3);
        assertEquals(-7.0, parsed.get(63).asNumber(), 1e-6);
    }

    @Test
    void clipboardParserAcceptsBareLinesCommentsAndClampsOutOfRange() {
        String raw = """
                # Waypoint table
                100
                "Station Alpha"
                200: 999
                10= (1, 2, 3)
                """;
        Map<Integer, WireValue> parsed = MemoryBankLogic.parseClipboardTable(raw, 64);
        assertEquals(100.0, parsed.get(0).asNumber(), 1e-6);
        assertEquals("Station Alpha", parsed.get(1).asString());
        assertFalse(parsed.containsKey(200), "Address >= capacity must be ignored");
        assertEquals(2.0, parsed.get(10).asVector().y(), 1e-6);
    }

    @Test
    void capacityPresetsAndAddressClampingWorkCleanly() {
        assertEquals(128, MemoryBankLogic.nextCapacityPreset(64));
        assertEquals(256, MemoryBankLogic.nextCapacityPreset(128));
        assertEquals(64, MemoryBankLogic.nextCapacityPreset(256));

        assertEquals(0, MemoryBankLogic.clampAddress(-5, 64));
        assertEquals(63, MemoryBankLogic.clampAddress(999, 64));
        assertEquals(0, MemoryBankLogic.clampAddress(Double.NaN, 64));
    }

    @Test
    void memoryBankChipIsRegisteredInCatalogAtTier2() {
        var entry = ChipCatalog.byIdOrNull("chip:memory_bank");
        assertNotNull(entry);
        assertEquals(ChipTier.TIER_2, entry.tier());
        assertFalse(entry.creativeOnly());
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("memory_bank", ""));
    }
}
