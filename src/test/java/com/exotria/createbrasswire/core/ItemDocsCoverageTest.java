package com.exotria.createbrasswire.core;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemDocsCoverageTest {

    private static final Pattern ENTRY_PATTERN = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private static final List<String> ALL_ITEMS = List.of(
            "wiring_tool",
            "blank_brass_chip",
            "blank_electron_chip",
            "blank_precision_chip",
            "wire_gate",
            "constant_value",
            "wire_button",
            "wire_indicator",
            "chip_label_plate",
            "wire_rgb_lamp",
            "redstone_bridge",
            "wire_display_target",
            "wire_display_source",
            "wire_redstone_link",
            "wire_logistics_bridge",
            "sable_vehicle_sensor",
            "wire_screen",
            "fx_emitter",
            "black_box_logger",
            "brass_throttle_lever",
            "brass_panel_slider",
            "cockpit_button",
            "clawfoot_bathtub",
            "brass_containment_pod",
            "aviator_captain_chair",
            "bucket_seat",
            "wired_speed_regulator",
            "wired_stepper",
            "precision_servo",
            "wired_linear_controller",
            "harmonic_dynamo",
            "resonant_capacitor",
            "resonant_mill",
            "resonant_crystal_cluster",
            "raw_resonant_ore",
            "resonant_shard",
            "resonant_dust",
            "brass_punchcard",
            "high_density_punchcard",
            "brass_card_deck",
            "brass_punchcard_carousel",
            "resurfaced_vinyl_disc",
            "brass_phonograph",
            "network_stock_link",
            "wire_touchscreen",
            "brass_pressure_plate",
            "brass_tripwire_hook",
            "spun_brass_wire",
            "wired_brass_rail",
            "brass_ranger",
            "brass_gimbal_aimer",
            "wire_sculk_sensor",
            "electromagnetic_docking_coupler",
            "wired_brass_winch",
            "brass_linear_thruster",
            "brass_vector_thruster",
            "brass_flywheel_gyro",
            "liquid_slime_bucket",
            "wired_shipyard_nozzle",
            "phase_block",
            "optical_brass_conduit",
            "resonant_calibrator",
            "calibrated_resonant_lens",
            "interdimensional_radio_core",
            "handheld_signal_radio",
            "brass_laser_designator",
            "brass_spectrum_analyzer",
            "wire_speaker",
            "interdimensional_radio_relay",
            "multiplexed_radio_mast",
            "personal_transceiver",
            "brass_transponder",
            "hud_transmitter",
            "aviator_monocle",
            "wire_camera",
            "holo_projector",
            "precision_etcher",
            "lightning_harvester",
            "wired_articulated_arm",
            "resonant_dish",
            "seismic_thumper",
            "sculk_stasis_jar",
            "replica_automaton_head",
            "phase_stabilizer",
            "phase_shift_harness",
            "gimbal_barrel_flak",
            "gimbal_barrel_searchlight",
            "gimbal_barrel_grapple",
            "gimbal_barrel_extinguisher",
            "gimbal_barrel_resonant",
            "brass_signal_flare",
            "brass_launch_mortar",
            "brass_recall_pod",
            "clockwork_drone",
            "brass_drone_dock",
            "computer_interface"
    );

    private static final List<String> CREATIVE_ONLY_ITEMS = List.of(
            "creative_linear_thruster",
            "creative_vector_thruster",
            "creative_hoverball",
            "wire_portal",
            "wire_chunkloader",
            "makers_cache",
            "harmonic_vault",
            "warden_heart_jar",
            "automaton_head"
    );

    @Test
    void everyBrasswireItemHasCompleteTooltipAndJeiDocumentation() throws Exception {
        Path langPath = Path.of("src/main/resources/assets/create_brasswire/lang/en_us.json");
        assertTrue(Files.isRegularFile(langPath), "en_us.json must exist");

        String raw = Files.readString(langPath);
        Map<String, String> lang = new HashMap<>();
        Matcher m = ENTRY_PATTERN.matcher(raw);
        while (m.find()) {
            lang.put(m.group(1), m.group(2));
        }

        List<String> sharedKeys = List.of(
                "tooltip.create_brasswire.hold_shift_prefix",
                "tooltip.create_brasswire.hold_shift_suffix",
                "tooltip.create_brasswire.section.usage",
                "tooltip.create_brasswire.section.ports",
                "tooltip.create_brasswire.section.tip",
                "jei.create_brasswire.header.usage",
                "jei.create_brasswire.header.ports",
                "jei.create_brasswire.header.tip",
                "jei.create_brasswire.shared_quickstart"
        );
        for (String key : sharedKeys) {
            assertTrue(lang.containsKey(key), "Missing shared doc key: " + key);
            assertFalse(lang.get(key).isBlank(), "Blank shared doc key: " + key);
        }

        List<String> suffixes = List.of(".summary", ".usage", ".ports", ".tip");
        for (String id : ALL_ITEMS) {
            for (String suffix : suffixes) {
                String key = "tooltip.create_brasswire." + id + suffix;
                assertTrue(lang.containsKey(key), "Missing item doc key: " + key);
                assertFalse(lang.get(key).isBlank(), "Blank item doc key: " + key);
            }
        }
        for (String id : CREATIVE_ONLY_ITEMS) {
            for (String suffix : suffixes) {
                String key = "tooltip.create_brasswire." + id + suffix;
                assertTrue(lang.containsKey(key), "Missing creative item doc key: " + key);
                assertFalse(lang.get(key).isBlank(), "Blank creative item doc key: " + key);
            }
        }
    }

    @Test
    void everyBrasswireItemHasASurvivalCraftingRecipe() {
        Path recipeDir = Path.of("src/main/resources/data/create_brasswire/recipe");
        assertTrue(Files.isDirectory(recipeDir), "recipe directory must exist");
        for (String id : ALL_ITEMS) {
            Path recipe = recipeDir.resolve(id + ".json");
            assertTrue(Files.isRegularFile(recipe), "Missing survival crafting recipe: " + recipe);
        }
        for (String id : CREATIVE_ONLY_ITEMS) {
            Path recipe = recipeDir.resolve(id + ".json");
            assertFalse(Files.exists(recipe), "Creative/Admin item must NOT have a survival crafting recipe: " + recipe);
        }
    }
}
