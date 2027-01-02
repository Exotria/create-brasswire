package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.gate.GateCategory;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.WireGateOp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Canonical catalog of all 3x3 micro-modules flashable by the Toolgun's {@code Chip Placer} mode,
 * mapping every gate, control chip, and bridge/sensor chip to its {@link ChipTier} substrate,
 * {@link ChipCategory} tab, and 32x32 faceplate sprite.
 */
public final class ChipCatalog {

    public static final String DEFAULT_ENTRY_ID = "gate:add";

    /** Default pinned Favorites row for a freshly crafted Brass Toolgun (sorted Tier -> A-Z). */
    public static final List<String> DEFAULT_FAVORITES = List.of(
            "gate:add",
            "block:redstone_bridge",
            "gate:conditional_rule",
            "chip:constant",
            "chip:button",
            "chip:indicator",
            "gate:pid_controller",
            "gate:formula"
    );

    private static final Set<String> TIER_3_GATES = Set.of(
            "formula"
    );

    private static final Set<String> TIER_2_GATES = Set.of(
            "pid_controller",
            "smoother",
            "drift_blocker",
            "low_pass",
            "timer_oscillator",
            "delay_ticks",
            "pulse_extender",
            "counter",
            "d_latch",
            "sr_latch",
            "toggle_ff",
            "hold_value",
            "quat_angle_delta",
            "quat_slerp",
            "world_to_local",
            "local_to_world",
            "vec_rotate_angles",
            "format",
            "control_mixer"
    );

    private static final Map<String, ChipCatalogEntry> ENTRIES = new LinkedHashMap<>();
    private static final List<ChipCatalogEntry> ORDERED;

    static {
        // 1. Core I/O & decorative 3x3 surface chips on WireGateBlock
        register(new ChipCatalogEntry(
                "chip:constant", "Constant Value",
                "4-channel typed constant emitter (Number, String, or Vector3)",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "constant", "", "const_num"
        ));
        register(new ChipCatalogEntry(
                "chip:button", "Wire Button",
                "Illuminated 3D momentary/toggle pushbutton with Lamp input & optional hardware modifiers",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "button", "", "btn_mom_off"
        ));
        register(new ChipCatalogEntry(
                "chip:micro_slider", "Micro-Slider",
                "Direct-drag 3x3 analog slider with fine control & optional hardware modifiers",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "micro_slider", "", "micro_slider_2"
        ));
        register(new ChipCatalogEntry(
                "chip:micro_lever", "Micro-Lever",
                "Direct-drag 3x3 cockpit lever with optional throttle detents & spring-return",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "micro_lever", "", "micro_lever_2"
        ));
        register(new ChipCatalogEntry(
                "chip:micro_rotary", "Micro-Rotary Selector",
                "Direct-drag 3x3 rotary switch with configurable stepped positions",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "micro_rotary", "", "micro_rotary_0"
        ));
        register(new ChipCatalogEntry(
                "chip:terminal_post", "Brass Terminal Post",
                "3x3 wire span extender with right-click Isolation Breaker & live Test-Tap port",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "terminal_post", "", "terminal_post_closed"
        ));
        register(new ChipCatalogEntry(
                "chip:keypad", "Rotary Keypad",
                "3x3 numeric entry keypad & optional PIN access lock",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "keypad", "", "keypad_idle"
        ));
        register(new ChipCatalogEntry(
                "chip:indicator", "Wire Indicator",
                "Compact RGB status lamp chip lit by any truthy signal",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "indicator", "", "ind_on"
        ));
        register(new ChipCatalogEntry(
                "chip:mini_digits", "Mini 3-Digit Indicator",
                "Compact 3-character live numeric readout on a 3x3 panel cell",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "mini_digits", "", "mini_digits_bg"
        ));
        register(new ChipCatalogEntry(
                "chip:micro_dial", "Micro-Dial Gauge",
                "3x3 brass-bezel analog needle gauge with configurable Min/Max range",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "micro_dial", "", "micro_dial_bg"
        ));
        register(new ChipCatalogEntry(
                "chip:micro_bargraph", "Micro-Bargraph",
                "3x3 8-segment vertical meter with emerald-to-crimson ramp or RGB tint",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "micro_bargraph", "", "micro_bargraph_bg"
        ));
        register(new ChipCatalogEntry(
                "chip:micro_scope", "Micro-Scope Sparkline",
                "3x3 rolling 16-sample phosphor waveform sparkline readout",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "micro_scope", "", "micro_scope_bg"
        ));
        register(new ChipCatalogEntry(
                "chip:annunciator_lamp", "Annunciator Lamp",
                "3x3 flashing cockpit jewel warning lamp with Ack latch reset",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "annunciator_lamp", "", "annunciator_on"
        ));
        register(new ChipCatalogEntry(
                "chip:annunciator_chime", "Brass Annunciator Chime",
                "3x3 rising-edge panel chime & alert buzzer (Chime/Bell/Alert/Ping)",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "annunciator_chime", "", "chime_ring"
        ));
        register(new ChipCatalogEntry(
                "chip:label_plate", "Chip Label Plate",
                "Non-wireable decorative icon plaque & custom text nameplate",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "label_plate", "", "label_text"
        ));
        register(new ChipCatalogEntry(
                "chip:black_box_logger", "Black-Box Logger",
                "Flight-recorder ring buffer with Auto-Watch fault capture",
                ChipCategory.SIGNAL_DATA, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "black_box_logger", "", "black_box_idle"
        ));

        // 2. Dedicated 3x3 I/O, FX, Create bridge & Sable sensor blocks
        register(new ChipCatalogEntry(
                "block:redstone_bridge", "Analog Redstone Bridge",
                "0-15 analog & digital bridge between Redstone and Brasswire",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "redstone_bridge", "", "rs_split_off"
        ));
        register(new ChipCatalogEntry(
                "block:fx_emitter", "FX Emitter Chip",
                "Configurable Particles, Trail Ribbon, and Tesla Arc FX chip",
                ChipCategory.IO_CONTROLS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "fx_emitter", "", "fx_particles"
        ));
        register(new ChipCatalogEntry(
                "block:wire_display_target", "Wire Display Target",
                "Reads Create Display Link lines into typed String & Number ports",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                "wire_display_target", "", "", "dt_valid"
        ));
        register(new ChipCatalogEntry(
                "block:wire_display_source", "Wire Display Source",
                "Formats any Brasswire signal for Create Display Boards & Nixie Tubes",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                "wire_display_source", "", "", "ds_active"
        ));
        register(new ChipCatalogEntry(
                "block:wire_redstone_link", "Wire Redstone Link",
                "Wireless Create Redstone Link transceiver with 2-item frequency",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                "wire_redstone_link", "", "", "rl_rx_on"
        ));
        register(new ChipCatalogEntry(
                "block:wire_logistics_bridge", "Stock Logistics Bridge",
                "Create 6.0 Stock Network monitor & automated package requester",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                "wire_logistics_bridge", "", "", "lb_ready"
        ));
        register(new ChipCatalogEntry(
                "block:sable_vehicle_sensor", "Sable Vehicle Sensor",
                "3D attitude, velocity, angular rate & GPS telemetry for airships/contraptions",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "sable_vehicle_sensor", "", "vs_active"
        ));
        register(new ChipCatalogEntry(
                "chip:pod_controller", "Pod / Seat Controller",
                "Links to Create & Brasswire seats for pilot controls, lock, eject & telemetry",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "pod_controller", "", "pod_linked"
        ));
        register(new ChipCatalogEntry(
                "chip:packager_router", "Packager Route Writer",
                "Sets package address & triggers Create Packagers/Repackagers (adjacent or linked)",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "packager_router", "", "packager_active"
        ));
        register(new ChipCatalogEntry(
                "chip:schematicannon_controller", "Schematicannon Controller",
                "Controls Run/Pause/Stop & monitors progress/fuel on Create Schematicannons",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "schematicannon_controller", "", "schematicannon_running"
        ));
        register(new ChipCatalogEntry(
                "chip:manifest_chip", "Manifest / Recipe Chip",
                "Decomposes recipes/blueprints into a compiled shopping list for Network Stock Links",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "manifest_chip", "", "manifest_ready"
        ));
        register(new ChipCatalogEntry(
                "chip:block_reader", "Block / NBT Reader",
                "Universal BlockState, NBT field picker (FieldA..D), Capability & Slot Item reader",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_3,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "block_reader", "", "block_reader_active"
        ));
        register(new ChipCatalogEntry(
                "chip:cam_sequencer", "Cam-Drum Sequencer",
                "Visual multi-track timeline sequencer (4x16 Simple / 8x32 Adv) with Scrub & Brass Punchcard cartridge",
                ChipCategory.TIMING_CONTROL, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "cam_sequencer", "", "cam_sequencer_icon"
        ));
        register(new ChipCatalogEntry(
                "chip:curve_lut", "Brass Curve / LUT Chip",
                "Visual 1D transfer curve / lookup table (2-8 draggable points, Linear/Smooth/Step & range scaling)",
                ChipCategory.LOGIC_MATH, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "curve_lut", "", "curve_lut_icon"
        ));
        register(new ChipCatalogEntry(
                "chip:filter_coupler", "Wired Filter Coupler",
                "Dynamically drives an adjacent or linked Create filter slot (Brass Funnel, Smart Chute, Deployer) from an ItemFilter wire; restores original safely when unwired",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "filter_coupler", "", "filter_coupler_active"
        ));
        register(new ChipCatalogEntry(
                "chip:spline_track", "Brass Spline / Waypoint Track",
                "Multi-node 3D Catmull-Rom spline track (2-16 relative waypoints, arc-length constant speed, Pitch/Yaw & 3D guide ribbon)",
                ChipCategory.SIGNAL_DATA, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "spline_track", "", "spline_track_active"
        ));
        register(new ChipCatalogEntry(
                "chip:chronometer", "Brass Chronometer",
                "Animated brass clock outputting WorldTime, TimeOfDay, Hour, Minute, DayCount, and configurable Alarm pulse",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "chronometer", "", "chronometer_bg"
        ));
        register(new ChipCatalogEntry(
                "chip:weather_sensor", "Weather / Hydro Sensor",
                "Reads rain, thunder, sky/block light, SunElevation/SunVec, MoonPhase, Submerged/FluidId, bounded WaterDepth, and NearbyFire",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "weather_sensor", "", "weather_sensor_active"
        ));
        register(new ChipCatalogEntry(
                "chip:accelerometer", "Accelerometer / Impact Sensor",
                "Measures linear acceleration AccelVec (m/s^2), GForce, and rising-edge Impact pulse on moving vehicles",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "accelerometer", "", "accelerometer_idle"
        ));
        register(new ChipCatalogEntry(
                "chip:target_inspect", "Target Inspector",
                "Pure O(1) UUID Target unpacker: Name, Type, Position, Velocity, LookDir, Health, IsPlayer, IsHostile (0 world scan)",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "target_inspect", "", "target_inspect_active"
        ));
        register(new ChipCatalogEntry(
                "chip:resonance_tag", "Resonance Tag",
                "Named & color-coded spatial beacon tracked in O(1) by Tag Sensors (Sable-aware, 0 idle poll cost)",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "resonance_tag", "", "resonance_tag_on"
        ));
        register(new ChipCatalogEntry(
                "chip:tag_sensor", "Tag Sensor",
                "Detects matching Resonance Tags within radius (Detected, MatchCount, Distance, WorldPos, LocalOffset; 0 world scan)",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "tag_sensor", "", "tag_sensor_detected"
        ));
        register(new ChipCatalogEntry(
                "chip:gps_compass", "GPS / Compass Chip",
                "Sable-aware Position/Velocity/Facing & Compass/Lodestone/Waypoint navigation (TargetPos, Direction, Heading, Distance, Valid)",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "gps_compass", "", "gps_compass_locked"
        ));
        register(new ChipCatalogEntry(
                "chip:wireless_transceiver", "Keyed Wireless Transceiver",
                "Private short-range (8-128m) typed ANY bidirectional radio link keyed via Sync Punchcard, Label, or Key/Channel wire",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "wireless_transceiver", "", "wireless_transceiver_linked"
        ));
        register(new ChipCatalogEntry(
                "chip:breach_detector", "Hull / Perimeter Breach Detector",
                "Event-driven block-break & explosion FIFO queue (0 idle TPS, 32 holes; Breached, BreachPos, BreachCount, Reset, [Adv] PopNext)",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_1,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "breach_detector", "", "breach_detector_armed"
        ));
        register(new ChipCatalogEntry(
                "chip:zone_census", "Zone Census",
                "Bounded room/belt occupancy sensor (8x5x8 default, max 16m, 64-cap, 1 category selector, Spectator/Invisible-safe)",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "zone_census", "", "zone_census_active"
        ));
        register(new ChipCatalogEntry(
                "chip:sublevel_proximity", "Sublevel / Contraption Sensor",
                "Detects nearby Sable airships & Create contraptions (Detected, ClosestSubLevel, Distance, RelativePos, Count)",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "sublevel_proximity", "", "sublevel_proximity_active"
        ));
        register(new ChipCatalogEntry(
                "chip:ultrasonic_rangefinder", "Ultrasonic Rangefinder",
                "Compact 3x3 fixed-axis short-range (1-16m) acoustic raycast for drone obstacle avoidance & landing gear flare",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "ultrasonic_rangefinder", "", "ultrasonic_hit"
        ));
        register(new ChipCatalogEntry(
                "chip:apply_force", "ApplyForce [Creative]",
                "Creative/OP server-clamped linear impulse injector for entities & Sable testbeds",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_3,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "apply_force", "", "creative_force_active", true
        ));
        register(new ChipCatalogEntry(
                "chip:apply_ang_force", "ApplyAngForce [Creative]",
                "Creative/OP server-clamped angular torque injector for Sable testbeds",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_3,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "apply_ang_force", "", "creative_ang_active", true
        ));
        register(new ChipCatalogEntry(
                "chip:keep_upright", "Keep Upright Gyro [Creative]",
                "Creative/OP instant zero-fuel attitude stabilizer keeping test platforms dead level",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_3,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "keep_upright", "", "creative_upright_active", true
        ));
        register(new ChipCatalogEntry(
                "chip:sable_directory", "Sable Directory [Creative]",
                "Creative/OP directory enumerating nearby Sable sublevels by optional name filter & index",
                ChipCategory.BRIDGES_SENSORS, ChipTier.TIER_3,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "sable_directory", "", "sable_directory_active", true
        ));
        register(new ChipCatalogEntry(
                "chip:memory_bank", "High-Speed Memory (RAM / ROM)",
                "Indexed 64-256 typed cell storage chip with dual-port read, ROM lock, GUI table editor & Clipboard Copy/Paste",
                ChipCategory.SIGNAL_DATA, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "memory_bank", "", "memory_bank_ram"
        ));
        register(new ChipCatalogEntry(
                "chip:batch_reader", "Local Batch Reader",
                "Aggregates Sum, Avg, Min, Max & Count across identically named local group members (0 idle TPS)",
                ChipCategory.SIGNAL_DATA, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "batch_reader", "", "batch_reader_active"
        ));
        register(new ChipCatalogEntry(
                "chip:action_broadcaster", "Action Group Broadcaster",
                "Pushes one ANY command in lockstep to all matching named local group receivers (or acts as receiver when CommandIn unwired)",
                ChipCategory.SIGNAL_DATA, ChipTier.TIER_2,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "action_broadcaster", "", "action_broadcaster_active"
        ));
        register(new ChipCatalogEntry(
                "chip:brass_ic", "Etched Brass IC",
                "Editable & nestable sub-circuit micro-chip (max depth 3, up to 8 typed external pins, 0 CPU when Enable=0)",
                ChipCategory.SIGNAL_DATA, ChipTier.TIER_3,
                ChipCatalogEntry.BLOCK_WIRE_GATE, "brass_ic", "", "brass_ic_active"
        ));

        // 3. All registered GateRegistry micro-gates
        for (WireGateOp op : GateRegistry.all()) {
            register(new ChipCatalogEntry(
                    "gate:" + op.id(),
                    op.displayName(),
                    op.description(),
                    mapGateCategory(op.category()),
                    tierForGate(op.id()),
                    ChipCatalogEntry.BLOCK_WIRE_GATE,
                    "gate",
                    op.id(),
                    "gate_" + op.id()
            ));
        }

        List<ChipCatalogEntry> sorted = new ArrayList<>(ENTRIES.values());
        sorted.sort(java.util.Comparator
                .comparing(ChipCatalogEntry::tier)
                .thenComparing(e -> e.displayName().toLowerCase(java.util.Locale.ROOT))
                .thenComparing(ChipCatalogEntry::id));
        ORDERED = List.copyOf(sorted);
    }

    private ChipCatalog() {}

    private static void register(ChipCatalogEntry entry) {
        ENTRIES.put(entry.id(), entry);
    }

    private static ChipCategory mapGateCategory(GateCategory cat) {
        return switch (cat) {
            case ARITHMETIC, COMPARISON, LOGIC -> ChipCategory.LOGIC_MATH;
            case MEMORY_TIME -> ChipCategory.TIMING_CONTROL;
            case STRING, VECTOR -> ChipCategory.SIGNAL_DATA;
        };
    }

    public static List<ChipCatalogEntry> all() {
        return ORDERED;
    }

    public static Map<String, ChipCatalogEntry> byIdMap() {
        return Collections.unmodifiableMap(ENTRIES);
    }

    public static boolean contains(String id) {
        return id != null && ENTRIES.containsKey(id);
    }

    public static ChipCatalogEntry getOrDefault(String id) {
        if (id != null && ENTRIES.containsKey(id)) {
            return ENTRIES.get(id);
        }
        return ENTRIES.get(DEFAULT_ENTRY_ID);
    }

    public static ChipCatalogEntry byIdOrNull(String id) {
        return id == null ? null : ENTRIES.get(id);
    }

    /** Filters catalog entries by category tab and free-text search query (sorted Tier -> A-Z). */
    public static List<ChipCatalogEntry> filter(ChipCategory category, String query) {
        return filter(category, null, query);
    }

    /** Filters catalog entries by category tab, optional {@link ChipTier}, and free-text query (sorted Tier -> A-Z). */
    public static List<ChipCatalogEntry> filter(ChipCategory category, ChipTier tierFilter, String query) {
        List<ChipCatalogEntry> result = new ArrayList<>();
        ChipCategory effectiveCat = category == null ? ChipCategory.ALL : category;
        for (ChipCatalogEntry entry : ORDERED) {
            if (effectiveCat != ChipCategory.ALL && entry.category() != effectiveCat) {
                continue;
            }
            if (tierFilter != null && entry.tier() != tierFilter) {
                continue;
            }
            if (entry.matchesQuery(query)) {
                result.add(entry);
            }
        }
        return result;
    }

    /** Resolves the Blank Chip substrate tier required for any {@link GateRegistry} gate ID. */
    public static ChipTier tierForGate(String gateId) {
        if (gateId == null || gateId.isEmpty()) {
            return ChipTier.TIER_1;
        }
        if (TIER_3_GATES.contains(gateId)) {
            return ChipTier.TIER_3;
        }
        if (TIER_2_GATES.contains(gateId)) {
            return ChipTier.TIER_2;
        }
        return ChipTier.TIER_1;
    }

    /** Resolves the Blank Chip tier for a slot on {@code wire_gate} by serialized {@code ChipSlotKind}. */
    public static ChipTier tierForWireGateSlot(String slotKindName, String gateId) {
        if ("gate".equalsIgnoreCase(slotKindName)) {
            return tierForGate(gateId);
        }
        if ("block_reader".equalsIgnoreCase(slotKindName)
                || "apply_force".equalsIgnoreCase(slotKindName)
                || "apply_ang_force".equalsIgnoreCase(slotKindName)
                || "keep_upright".equalsIgnoreCase(slotKindName)
                || "sable_directory".equalsIgnoreCase(slotKindName)
                || "brass_ic".equalsIgnoreCase(slotKindName)) {
            return ChipTier.TIER_3;
        }
        if ("fx_emitter".equalsIgnoreCase(slotKindName)
                || "sable_vehicle_sensor".equalsIgnoreCase(slotKindName)
                || "black_box_logger".equalsIgnoreCase(slotKindName)
                || "pod_controller".equalsIgnoreCase(slotKindName)
                || "packager_router".equalsIgnoreCase(slotKindName)
                || "schematicannon_controller".equalsIgnoreCase(slotKindName)
                || "manifest_chip".equalsIgnoreCase(slotKindName)
                || "cam_sequencer".equalsIgnoreCase(slotKindName)
                || "curve_lut".equalsIgnoreCase(slotKindName)
                || "filter_coupler".equalsIgnoreCase(slotKindName)
                || "spline_track".equalsIgnoreCase(slotKindName)
                || "accelerometer".equalsIgnoreCase(slotKindName)
                || "tag_sensor".equalsIgnoreCase(slotKindName)
                || "wireless_transceiver".equalsIgnoreCase(slotKindName)
                || "zone_census".equalsIgnoreCase(slotKindName)
                || "sublevel_proximity".equalsIgnoreCase(slotKindName)
                || "ultrasonic_rangefinder".equalsIgnoreCase(slotKindName)
                || "memory_bank".equalsIgnoreCase(slotKindName)
                || "batch_reader".equalsIgnoreCase(slotKindName)
                || "action_broadcaster".equalsIgnoreCase(slotKindName)) {
            return ChipTier.TIER_2;
        }
        return ChipTier.TIER_1;
    }

    /** Resolves the Blank Chip tier for a dedicated 3x3 block registry path (e.g. {@code "fx_emitter"}). */
    public static ChipTier tierForDedicatedBlock(String blockPath) {
        if (blockPath == null || blockPath.isEmpty()) {
            return ChipTier.TIER_1;
        }
        ChipCatalogEntry entry = ENTRIES.get("block:" + blockPath);
        return entry != null ? entry.tier() : ChipTier.TIER_1;
    }

    /** Resolves the Blank Chip tier for a standalone chip item registry path when wiping to blank. */
    public static ChipTier tierForChipItemPath(String itemPath, String savedEntryId) {
        if (savedEntryId != null && !savedEntryId.isEmpty()) {
            ChipCatalogEntry saved = ENTRIES.get(savedEntryId);
            if (saved != null) {
                return saved.tier();
            }
        }
        if (itemPath == null || itemPath.isEmpty()) {
            return null;
        }
        return switch (itemPath) {
            case "wire_gate", "constant_value", "wire_button", "wire_indicator",
                    "chip_label_plate", "redstone_bridge" -> ChipTier.TIER_1;
            case "fx_emitter", "wire_display_target", "wire_display_source",
                    "wire_redstone_link", "wire_logistics_bridge", "sable_vehicle_sensor",
                    "black_box_logger" -> ChipTier.TIER_2;
            default -> null;
        };
    }
}
