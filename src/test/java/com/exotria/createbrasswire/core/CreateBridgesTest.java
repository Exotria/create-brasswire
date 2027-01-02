package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.logistics.CreateBridgeLogic;
import com.exotria.createbrasswire.core.logistics.CreateBridgeLogic.ManifestEntry;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipCategory;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreateBridgesTest {

    @Test
    void parseManifestSupportsDelimitersCountsTagsAndCap() {
        assertTrue(CreateBridgeLogic.parseManifest(null).isEmpty());
        assertTrue(CreateBridgeLogic.parseManifest("   ; , \n ").isEmpty());

        List<ManifestEntry> entries = CreateBridgeLogic.parseManifest(
                "minecraft:iron_ingot=32; #c:plates/brass:16, create:andesite_alloy x12\nminecraft:oak_log"
        );
        assertEquals(4, entries.size());

        assertEquals("minecraft:iron_ingot", entries.get(0).spec().id());
        assertFalse(entries.get(0).spec().isTag());
        assertEquals(32, entries.get(0).count());

        assertEquals("c:plates/brass", entries.get(1).spec().id());
        assertTrue(entries.get(1).spec().isTag());
        assertEquals(16, entries.get(1).count());

        assertEquals("create:andesite_alloy", entries.get(2).spec().id());
        assertEquals(12, entries.get(2).count());

        assertEquals("minecraft:oak_log", entries.get(3).spec().id());
        assertEquals(1, entries.get(3).count());

        // Clamp count to [1, MAX_REQUEST_COUNT]
        List<ManifestEntry> clamped = CreateBridgeLogic.parseManifest("minecraft:stone=999; minecraft:dirt=0");
        assertEquals(CreateBridgeLogic.MAX_REQUEST_COUNT, clamped.get(0).count());
        assertEquals(1, clamped.get(1).count());

        // Enforce MAX_MANIFEST_ENTRIES cap
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            many.append("minecraft:item_").append(i).append("=2;");
        }
        assertEquals(CreateBridgeLogic.MAX_MANIFEST_ENTRIES, CreateBridgeLogic.parseManifest(many.toString()).size());
    }

    @Test
    void gracePeriodAndAddressSanitizationAndProgressClampingWork() {
        assertFalse(CreateBridgeLogic.isInGracePeriod(-1L, 0L));
        assertTrue(CreateBridgeLogic.isInGracePeriod(100L, 100L));
        assertTrue(CreateBridgeLogic.isInGracePeriod(100L, 119L));
        assertFalse(CreateBridgeLogic.isInGracePeriod(100L, 120L));
        assertFalse(CreateBridgeLogic.isInGracePeriod(100L, 99L));

        assertEquals("", CreateBridgeLogic.sanitizePackagerAddress(null));
        assertEquals("North Foundry", CreateBridgeLogic.sanitizePackagerAddress("  North\n\t Found\rry \u0007 "));
        String longAddr = "a".repeat(120);
        assertEquals(CreateBridgeLogic.MAX_PACKAGER_ADDRESS_LENGTH,
                CreateBridgeLogic.sanitizePackagerAddress(longAddr).length());

        assertEquals("running", CreateBridgeLogic.formatSchematicannonStatus("RUNNING"));
        assertEquals("paused", CreateBridgeLogic.formatSchematicannonStatus(" paused "));
        assertEquals("stopped", CreateBridgeLogic.formatSchematicannonStatus("STOPPED"));
        assertEquals("stopped", CreateBridgeLogic.formatSchematicannonStatus(null));
        assertEquals("stopped", CreateBridgeLogic.formatSchematicannonStatus("weird"));

        assertEquals(0.0, CreateBridgeLogic.clampProgress(Float.NaN), 1e-9);
        assertEquals(0.0, CreateBridgeLogic.clampProgress(Float.POSITIVE_INFINITY), 1e-9);
        assertEquals(0.0, CreateBridgeLogic.clampProgress(-0.5f), 1e-9);
        assertEquals(1.0, CreateBridgeLogic.clampProgress(1.5f), 1e-9);
        assertEquals(0.42f, CreateBridgeLogic.clampProgress(0.42f), 1e-6);
    }

    @Test
    void lockedNetworkAuthAndBridgeLinkDistanceAreEnforced() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();

        assertTrue(CreateBridgeLogic.isLockedNetworkAuthorized(false, alice, bob));
        assertTrue(CreateBridgeLogic.isLockedNetworkAuthorized(false, null, null));
        assertTrue(CreateBridgeLogic.isLockedNetworkAuthorized(true, alice, alice));
        assertFalse(CreateBridgeLogic.isLockedNetworkAuthorized(true, alice, bob));
        assertFalse(CreateBridgeLogic.isLockedNetworkAuthorized(true, alice, null));
        assertFalse(CreateBridgeLogic.isLockedNetworkAuthorized(true, null, alice));

        assertFalse(CreateBridgeLogic.isBridgeLinkWithinRange(null));
        assertFalse(CreateBridgeLogic.isBridgeLinkWithinRange(GridPos.ZERO));
        assertTrue(CreateBridgeLogic.isBridgeLinkWithinRange(new GridPos(32, 0, 0)));
        assertFalse(CreateBridgeLogic.isBridgeLinkWithinRange(new GridPos(33, 0, 0)));
        assertFalse(CreateBridgeLogic.isBridgeLinkWithinRange(new GridPos(24, 24, 0)));
    }

    @Test
    void catalogAndStatePolicyExposeNewCreateBridgeModules() {
        ChipCatalogEntry packager = ChipCatalog.byIdOrNull("chip:packager_router");
        assertNotNull(packager, "chip:packager_router must be registered");
        assertEquals(ChipCategory.BRIDGES_SENSORS, packager.category());
        assertEquals(ChipTier.TIER_2, packager.tier());
        assertEquals("packager_router", packager.slotKindId());
        assertEquals("packager_active", packager.spriteKey());
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("packager_router", ""));

        ChipCatalogEntry cannon = ChipCatalog.byIdOrNull("chip:schematicannon_controller");
        assertNotNull(cannon, "chip:schematicannon_controller must be registered");
        assertEquals(ChipCategory.BRIDGES_SENSORS, cannon.category());
        assertEquals(ChipTier.TIER_2, cannon.tier());
        assertEquals("schematicannon_controller", cannon.slotKindId());
        assertEquals("schematicannon_running", cannon.spriteKey());
        assertEquals(ChipTier.TIER_2, ChipCatalog.tierForWireGateSlot("schematicannon_controller", ""));

        assertFalse(ChipStatePolicy.isCreateMachineBridgeStateful("", false));
        assertTrue(ChipStatePolicy.isCreateMachineBridgeStateful("Foundry", false));
        assertTrue(ChipStatePolicy.isCreateMachineBridgeStateful("", true));
    }
}
