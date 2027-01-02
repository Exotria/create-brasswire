package com.exotria.createbrasswire.content.base;

/**
 * Chip types that can be freely mixed together on the same 3x3 circuit surface block
 * ({@link com.exotria.createbrasswire.content.gate.WireGateBlock}).
 */
public enum ChipSlotKind {
    GATE("gate"),
    CONSTANT("constant"),
    BUTTON("button"),
    INDICATOR("indicator"),
    LABEL_PLATE("label_plate"),
    REDSTONE_BRIDGE("redstone_bridge"),
    FX_EMITTER("fx_emitter"),
    SABLE_VEHICLE_SENSOR("sable_vehicle_sensor"),
    BLACK_BOX_LOGGER("black_box_logger"),
    MICRO_SLIDER("micro_slider"),
    MICRO_LEVER("micro_lever"),
    MICRO_ROTARY("micro_rotary"),
    TERMINAL_POST("terminal_post"),
    KEYPAD("keypad"),
    MINI_DIGITS("mini_digits"),
    MICRO_DIAL("micro_dial"),
    MICRO_BARGRAPH("micro_bargraph"),
    MICRO_SCOPE("micro_scope"),
    ANNUNCIATOR_LAMP("annunciator_lamp"),
    ANNUNCIATOR_CHIME("annunciator_chime"),
    POD_CONTROLLER("pod_controller"),
    PACKAGER_ROUTER("packager_router"),
    SCHEMATICANNON_CONTROLLER("schematicannon_controller"),
    MANIFEST_CHIP("manifest_chip"),
    BLOCK_READER("block_reader"),
    CAM_SEQUENCER("cam_sequencer"),
    CURVE_LUT("curve_lut"),
    FILTER_COUPLER("filter_coupler"),
    SPLINE_TRACK("spline_track"),
    CHRONOMETER("chronometer"),
    WEATHER_SENSOR("weather_sensor"),
    ACCELEROMETER("accelerometer"),
    TARGET_INSPECT("target_inspect"),
    RESONANCE_TAG("resonance_tag"),
    TAG_SENSOR("tag_sensor"),
    GPS_COMPASS("gps_compass"),
    WIRELESS_TRANSCEIVER("wireless_transceiver"),
    BREACH_DETECTOR("breach_detector"),
    ZONE_CENSUS("zone_census"),
    SUBLEVEL_PROXIMITY("sublevel_proximity"),
    ULTRASONIC_RANGEFINDER("ultrasonic_rangefinder"),
    APPLY_FORCE("apply_force"),
    APPLY_ANG_FORCE("apply_ang_force"),
    KEEP_UPRIGHT("keep_upright"),
    SABLE_DIRECTORY("sable_directory"),
    MEMORY_BANK("memory_bank"),
    BATCH_READER("batch_reader"),
    ACTION_BROADCASTER("action_broadcaster"),
    BRASS_IC("brass_ic");

    private final String serializedName;

    ChipSlotKind(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static ChipSlotKind byName(String name) {
        if (name == null || name.isEmpty()) {
            return GATE;
        }
        for (ChipSlotKind k : values()) {
            if (k.serializedName.equalsIgnoreCase(name)) {
                return k;
            }
        }
        return GATE;
    }
}
