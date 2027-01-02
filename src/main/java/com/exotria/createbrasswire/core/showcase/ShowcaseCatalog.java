package com.exotria.createbrasswire.core.showcase;

import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java exhibit catalog, drone-accessible boardwalk layout spec, and hot-swappable Tour Drone
 * personality Punchcard blueprints for Priority 5C's {@code Brasswire: Flatgrass Showcase}
 * World Preset &amp; Interactive "Wire Convention" Museum.
 */
public final class ShowcaseCatalog {

    public static final int BOARDWALK_WIDTH_BLOCKS = 7;          // >= 5..7 wide for Tour Drone clearance
    public static final int BOARDWALK_VERTICAL_CLEARANCE = 6;    // >= 4..5 open flight clearance
    public static final String FRANK_DISPLAY_NAME = "Frank the Volunteer";
    public static final String TOUR_DRONE_KEY = "wire_convention_tour_drone";
    public static final String TOUR_BRAIN_WIRELESS_KEY = "TOUR-BRAIN";
    public static final String TOUR_DRONE_MARQUEE = "NO FAKE AI - 100% WIRED! See my Brain Room!";
    public static final String PRESET_MARKER_BLOCK_ID = "create:brass_casing";

    private ShowcaseCatalog() {}

    /**
     * Pure-Java detector matching {@code create_brasswire:flatgrass_showcase}'s superflat layer
     * stack (recognizing the buried {@code create:brass_casing} foundation marker, plus the
     * 64-block {@code [1 bedrock, 62 dirt, 1 grass_block]} structureless signature) while never
     * matching Vanilla Classic Flat ({@code height = 4}) or custom survival superflat worlds.
     */
    public static boolean isShowcaseFlatLayerSignature(
            List<String> layerBlockIds,
            List<Integer> layerHeights,
            boolean hasStructureOverrides
    ) {
        if (layerBlockIds == null || layerHeights == null || layerBlockIds.size() != layerHeights.size()) {
            return false;
        }
        if (hasStructureOverrides || layerBlockIds.isEmpty()) {
            return false;
        }
        int totalHeight = 0;
        boolean hasMarker = false;
        for (int i = 0; i < layerBlockIds.size(); i++) {
            String id = layerBlockIds.get(i);
            int h = layerHeights.get(i) == null ? 0 : layerHeights.get(i);
            totalHeight += h;
            if (PRESET_MARKER_BLOCK_ID.equals(id) && h == 1) {
                hasMarker = true;
            }
        }
        String topBlock = layerBlockIds.get(layerBlockIds.size() - 1);
        if (!"minecraft:grass_block".equals(topBlock) || totalHeight != 64) {
            return false;
        }
        if (hasMarker) {
            return true;
        }
        return layerBlockIds.size() == 3
                && "minecraft:bedrock".equals(layerBlockIds.get(0)) && layerHeights.get(0) == 1
                && "minecraft:dirt".equals(layerBlockIds.get(1)) && layerHeights.get(1) == 62
                && layerHeights.get(2) == 1;
    }

    public enum AisleId {
        ENTRANCE("entrance", "Welcome Marquee & Tour Drone Pad", 0),
        AISLE_1_CHIPS("aisle1", "Aisle 1: 3x3 Chip Gallery & Gates", 14),
        AISLE_2_MEDIA("aisle2", "Aisle 2: Sequencing, Media & ICs", 28),
        AISLE_3_SCREENS("aisle3", "Aisle 3: Screens, Canvas & Holo", 42),
        AISLE_4_KINETICS("aisle4", "Aisle 4: Kinetics, Logistics & Dynamo", 56),
        AISLE_5_FRANK("aisle5", "Aisle 5: Sensors, Rails, Gimbal & Frank", 70),
        AISLE_6_ACOUSTICS("aisle6", "Aisle 6: Cockpit, Acoustics & Resonance", 84),
        AISLE_7_BRAIN("aisle7", "Finale: Tour Drone Brain & Caddy", 98);

        private final String cliName;
        private final String title;
        private final int zOffset;

        AisleId(String cliName, String title, int zOffset) {
            this.cliName = cliName;
            this.title = title;
            this.zOffset = zOffset;
        }

        public String cliName() { return cliName; }
        public String title() { return title; }
        public int zOffset() { return zOffset; }

        public static AisleId byCliName(String name) {
            if (name == null) return null;
            for (AisleId a : values()) {
                if (a.cliName.equalsIgnoreCase(name.trim())) return a;
            }
            return null;
        }
    }

    public record ExhibitSpec(String blockOrChipId, String placardTitle, AisleId aisle) {}

    public record DronePersonalityCard(
            int index,
            String cardName,
            int stripeRgb,
            Vec3d offsetFromPlayer,
            String screenMessage,
            String behaviorTag
    ) {
        public PunchcardData toPunchcardData() {
            return PunchcardData.punched(
                    cardName,
                    stripeRgb,
                    List.of(
                            WireValue.ofVector(offsetFromPlayer),
                            WireValue.ofString(screenMessage),
                            WireValue.ofString(behaviorTag),
                            WireValue.ofNumber(index)
                    )
            );
        }
    }

    /**
     * The 4 hot-swappable Tour Drone personality Punchcards loaded in the Grand Finale Brain Room
     * {@code Brass Punchcard Carousel} caddy!
     */
    public static List<DronePersonalityCard> tourDronePersonalityCards() {
        return List.of(
                new DronePersonalityCard(
                        1, "Card 1: Polite Tour Guide", 0xD97706,
                        new Vec3d(1.8, 1.6, 1.2),
                        "Welcome to the Wire Convention! 100% survival wiring!",
                        "GUIDE"
                ),
                new DronePersonalityCard(
                        2, "Card 2: Golden Retriever", 0x10B981,
                        new Vec3d(2.4, 2.0, 0.0),
                        "OH BOY ANOTHER CHIP! Look at those glowing wires!",
                        "ORBIT"
                ),
                new DronePersonalityCard(
                        3, "Card 3: Frank Security", 0xEF4444,
                        new Vec3d(0.0, 2.5, 0.0),
                        "[TRACKING HOSTILE: FRANK THE VOLUNTEER]",
                        "PATROL_FRANK"
                ),
                new DronePersonalityCard(
                        4, "Card 4: F5 YouTube Outro", 0x38BDF8,
                        new Vec3d(0.0, 1.7, 3.2),
                        "THANKS FOR VISITING THE WIRE CONVENTION!",
                        "OUTRO_TELEPROMPTER"
                )
        );
    }

    /**
     * Maps every registered {@link ChipCatalog} chip to its Wire Convention exhibition aisle so
     * {@code ShowcaseCoverageTest} guarantees no newly added chip is ever omitted.
     */
    public static Map<AisleId, List<ExhibitSpec>> buildCompleteExhibitCatalog() {
        Map<AisleId, List<ExhibitSpec>> map = new LinkedHashMap<>();
        for (AisleId a : AisleId.values()) {
            map.put(a, new ArrayList<>());
        }

        // Entrance exhibits
        map.get(AisleId.ENTRANCE).add(new ExhibitSpec("brass_tripwire_hook", "Welcome Tripwire", AisleId.ENTRANCE));
        map.get(AisleId.ENTRANCE).add(new ExhibitSpec("spun_brass_wire", "Spun Brass Wire", AisleId.ENTRANCE));
        map.get(AisleId.ENTRANCE).add(new ExhibitSpec("brass_pressure_plate", "Welcome Pressure Plate", AisleId.ENTRANCE));
        map.get(AisleId.ENTRANCE).add(new ExhibitSpec("brass_drone_dock", "Tour Drone Recall Pad", AisleId.ENTRANCE));
        map.get(AisleId.ENTRANCE).add(new ExhibitSpec("wire_screen", "Welcome Marquee", AisleId.ENTRANCE));
        map.get(AisleId.ENTRANCE).add(new ExhibitSpec("wire_chunkloader", "Entrance Link Loader", AisleId.ENTRANCE));

        // Aisle 1: 3x3 Chip Gallery & Live Logic Lab
        map.get(AisleId.AISLE_1_CHIPS).add(new ExhibitSpec("wire_gate", "3x3 Circuit Panel", AisleId.AISLE_1_CHIPS));
        map.get(AisleId.AISLE_1_CHIPS).add(new ExhibitSpec("wire_rgb_lamp", "Wire RGB Lamp", AisleId.AISLE_1_CHIPS));

        // Aisle 2: Sequencing, Physical Media & Optical Bus
        for (String id : List.of("brass_phonograph", "brass_card_deck", "brass_punchcard_carousel",
                "optical_brass_conduit", "precision_etcher")) {
            map.get(AisleId.AISLE_2_MEDIA).add(new ExhibitSpec(id, id, AisleId.AISLE_2_MEDIA));
        }

        // Aisle 3: Screens, Vector Canvas, Holo & Diagnostics
        for (String id : List.of("wire_screen", "wire_touchscreen", "holo_projector", "wire_camera", "hud_transmitter")) {
            map.get(AisleId.AISLE_3_SCREENS).add(new ExhibitSpec(id, id, AisleId.AISLE_3_SCREENS));
        }

        // Aisle 4: Create Kinetics, Bridges, Logistics, Dynamo & Hull Auto-Repair Arm
        for (String id : List.of("harmonic_dynamo", "resonant_crystal_cluster", "resonant_mill", "resonant_calibrator",
                "wired_speed_regulator", "wired_stepper", "precision_servo", "wired_linear_controller",
                "wire_display_target", "wire_display_source", "wire_redstone_link", "wire_logistics_bridge",
                "network_stock_link", "wired_articulated_arm",
                "brass_launch_mortar", "brass_recall_pod", "lightning_harvester")) {
            map.get(AisleId.AISLE_4_KINETICS).add(new ExhibitSpec(id, id, AisleId.AISLE_4_KINETICS));
        }

        // Aisle 5: Sensors, Wired Brass Rail, Quaternion Gimbal, Shipyard, Thrusters & Frank the Volunteer
        for (String id : List.of("wired_brass_rail", "brass_gimbal_aimer", "brass_ranger",
                "wired_shipyard_nozzle", "phase_block", "electromagnetic_docking_coupler",
                "wired_brass_winch", "wire_sculk_sensor",
                "brass_linear_thruster", "brass_vector_thruster", "brass_flywheel_gyro")) {
            map.get(AisleId.AISLE_5_FRANK).add(new ExhibitSpec(id, id, AisleId.AISLE_5_FRANK));
        }

        // Aisle 6: Cockpit, Seats, Acoustics, Wireless, Computer & Narrative Resonance
        for (String id : List.of("aviator_captain_chair", "bucket_seat", "brass_containment_pod", "clawfoot_bathtub",
                "brass_throttle_lever", "brass_panel_slider", "cockpit_button",
                "wire_speaker", "interdimensional_radio_relay", "multiplexed_radio_mast",
                "personal_transceiver", "computer_interface", "resonant_dish", "seismic_thumper",
                "makers_cache", "harmonic_vault", "sculk_stasis_jar", "warden_heart_jar",
                "automaton_head", "replica_automaton_head", "phase_stabilizer")) {
            map.get(AisleId.AISLE_6_ACOUSTICS).add(new ExhibitSpec(id, id, AisleId.AISLE_6_ACOUSTICS));
        }

        // Aisle 7: Grand Finale Drone Brain Room + Labeled Creative/Admin Alcove
        map.get(AisleId.AISLE_7_BRAIN).add(new ExhibitSpec("wire_chunkloader", "Showcase Brain Loader", AisleId.AISLE_7_BRAIN));
        map.get(AisleId.AISLE_7_BRAIN).add(new ExhibitSpec("brass_punchcard_carousel", "4-Card Personality Caddy", AisleId.AISLE_7_BRAIN));
        map.get(AisleId.AISLE_7_BRAIN).add(new ExhibitSpec("brass_card_deck", "Card Deck Reader", AisleId.AISLE_7_BRAIN));
        for (String id : List.of("creative_linear_thruster", "creative_vector_thruster", "creative_hoverball", "wire_portal")) {
            map.get(AisleId.AISLE_7_BRAIN).add(new ExhibitSpec(id, id, AisleId.AISLE_7_BRAIN));
        }

        // Automatically exhibit EVERY registered ChipCatalog entry in Aisle 1 (or matching specialty aisle)
        for (ChipCatalogEntry entry : ChipCatalog.all()) {
            AisleId targetAisle = classifyChipAisle(entry);
            map.get(targetAisle).add(new ExhibitSpec(entry.id(), entry.displayName(), targetAisle));
        }

        return Collections.unmodifiableMap(map);
    }

    public static AisleId classifyChipAisle(ChipCatalogEntry entry) {
        String id = entry.id();
        if (id.contains("sequencer") || id.contains("brass_ic") || id.contains("memory")) {
            return AisleId.AISLE_2_MEDIA;
        }
        if (id.contains("logger") || id.contains("scope") || id.contains("readout") || id.contains("lamp") || id.contains("chime")) {
            return AisleId.AISLE_3_SCREENS;
        }
        if (id.contains("manifest") || id.contains("packager") || id.contains("schematic")) {
            return AisleId.AISLE_4_KINETICS;
        }
        if (id.contains("pod") || id.contains("wireless") || id.contains("broadcaster")) {
            return AisleId.AISLE_6_ACOUSTICS;
        }
        return AisleId.AISLE_1_CHIPS;
    }

    public static Set<String> allExhibitedIds() {
        Set<String> ids = new LinkedHashSet<>();
        for (List<ExhibitSpec> specs : buildCompleteExhibitCatalog().values()) {
            for (ExhibitSpec s : specs) {
                ids.add(s.blockOrChipId());
            }
        }
        return ids;
    }
}
