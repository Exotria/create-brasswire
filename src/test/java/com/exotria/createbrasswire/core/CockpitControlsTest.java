package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.analog.CockpitControlMath;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CockpitControlsTest {

    @Test
    void handleStepQuantizationCoversAllFivePositions() {
        assertEquals(0, CockpitControlMath.quantizeHandleStep(-0.5));
        assertEquals(0, CockpitControlMath.quantizeHandleStep(0.0));
        assertEquals(1, CockpitControlMath.quantizeHandleStep(0.25));
        assertEquals(2, CockpitControlMath.quantizeHandleStep(0.5));
        assertEquals(3, CockpitControlMath.quantizeHandleStep(0.75));
        assertEquals(4, CockpitControlMath.quantizeHandleStep(1.0));
        assertEquals(4, CockpitControlMath.quantizeHandleStep(1.5));
        assertEquals(0, CockpitControlMath.quantizeHandleStep(Double.NaN));
    }

    @Test
    void cockpitBlockstatesModelsTexturesLootAndRecipesExist() {
        Path res = Path.of("src/main/resources");
        String[] blocks = {"brass_throttle_lever", "brass_panel_slider", "cockpit_button"};
        for (String b : blocks) {
            assertTrue(Files.isRegularFile(res.resolve("assets/create_brasswire/blockstates/" + b + ".json")),
                    "Missing blockstate for " + b);
            assertTrue(Files.isRegularFile(res.resolve("assets/create_brasswire/models/item/" + b + ".json")),
                    "Missing item model for " + b);
            assertTrue(Files.isRegularFile(res.resolve("data/create_brasswire/loot_table/blocks/" + b + ".json")),
                    "Missing loot table for " + b);
            assertTrue(Files.isRegularFile(res.resolve("data/create_brasswire/recipe/" + b + ".json")),
                    "Missing recipe for " + b);
        }

        String[] textures = {
                "cockpit_housing", "cockpit_brass", "slider_track",
                "throttle_slot", "button_cap", "safety_guard"
        };
        for (String t : textures) {
            assertTrue(Files.isRegularFile(res.resolve("assets/create_brasswire/textures/block/cockpit/" + t + ".png")),
                    "Missing cockpit texture: " + t);
        }
    }
}
