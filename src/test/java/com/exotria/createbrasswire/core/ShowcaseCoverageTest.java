package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog;
import com.exotria.createbrasswire.core.showcase.ShowcaseCatalog.DronePersonalityCard;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Automated coverage guard for Priority 5C's {@code Brasswire: Flatgrass Showcase} World Preset
 * &amp; Interactive "Wire Convention" Museum: verifies world preset files, drone-accessible
 * corridor clearance, all 4 Tour Drone personality Punchcards, and 100% {@code ChipCatalog}
 * exhibit coverage so newly added chips never get left out before recording!
 */
class ShowcaseCoverageTest {

    @Test
    void flatgrassShowcaseWorldPresetAndNormalTagExist() throws Exception {
        Path preset = Path.of("src/main/resources/data/create_brasswire/worldgen/world_preset/flatgrass_showcase.json");
        Path tag = Path.of("src/main/resources/data/minecraft/tags/worldgen/world_preset/normal.json");
        assertTrue(Files.isRegularFile(preset), "flatgrass_showcase.json world preset must exist");
        assertTrue(Files.isRegularFile(tag), "normal.json world_preset tag must exist");

        String presetText = Files.readString(preset);
        assertTrue(presetText.contains("\"minecraft:flat\""), "World preset must use minecraft:flat superflat generator");
        assertTrue(presetText.contains("\"minecraft:grass_block\""), "World preset must have crisp grass surface");

        String tagText = Files.readString(tag);
        assertTrue(tagText.contains("create_brasswire:flatgrass_showcase"),
                "normal.json world_preset tag must register create_brasswire:flatgrass_showcase");
    }

    @Test
    void boardwalkClearanceAndPersonalityPunchcardsMeetShowcaseSpec() {
        assertTrue(ShowcaseCatalog.BOARDWALK_WIDTH_BLOCKS >= 7,
                "Wire Convention boulevards must be >= 7 blocks wide for Tour Drone flight");
        assertTrue(ShowcaseCatalog.BOARDWALK_VERTICAL_CLEARANCE >= 5,
                "Wire Convention must keep >= 5 blocks vertical flight clearance");
        assertEquals("Frank the Volunteer", ShowcaseCatalog.FRANK_DISPLAY_NAME);

        List<DronePersonalityCard> cards = ShowcaseCatalog.tourDronePersonalityCards();
        assertEquals(4, cards.size(), "Brain Room must stock all 4 hot-swappable Tour Drone personality cards");
        for (DronePersonalityCard c : cards) {
            PunchcardData data = c.toPunchcardData();
            assertEquals(PunchcardData.CardKind.PUNCHED, data.kind());
            assertFalse(data.values().isEmpty());
        }
        assertTrue(cards.get(3).screenMessage().contains("WIRE CONVENTION"));
    }

    @Test
    void everyChipCatalogEntryIsExhibitedInWireConventionMuseum() {
        Set<String> exhibited = ShowcaseCatalog.allExhibitedIds();
        for (ChipCatalogEntry chip : ChipCatalog.all()) {
            assertTrue(exhibited.contains(chip.id()),
                    "ChipCatalog entry missing from Wire Convention ShowcaseCatalog: " + chip.id());
        }
    }
}
