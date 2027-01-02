package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.base.ChipBlockItem;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.create.WireLogisticsBridgeItem;
import com.exotria.createbrasswire.content.tool.BlankChipItem;
import com.exotria.createbrasswire.content.tool.PrecisionLensItem;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.tool.ChipTier;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    private ModItems() {}

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateBrasswire.MOD_ID);

    public static final DeferredItem<WiringToolItem> WIRING_TOOL =
            ITEMS.register("wiring_tool", () -> new WiringToolItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<PrecisionLensItem> PRECISION_LENS =
            ITEMS.register("precision_lens", () -> new PrecisionLensItem(new Item.Properties().stacksTo(1)));

    // Priority 2: Tiered stackable Blank Chip substrates flashed by the Brass Toolgun
    public static final DeferredItem<BlankChipItem> BLANK_BRASS_CHIP =
            ITEMS.register("blank_brass_chip", () -> new BlankChipItem(ChipTier.TIER_1, new Item.Properties()));

    public static final DeferredItem<BlankChipItem> BLANK_ELECTRON_CHIP =
            ITEMS.register("blank_electron_chip", () -> new BlankChipItem(ChipTier.TIER_2, new Item.Properties()));

    public static final DeferredItem<BlankChipItem> BLANK_PRECISION_CHIP =
            ITEMS.register("blank_precision_chip", () -> new BlankChipItem(ChipTier.TIER_3, new Item.Properties()));

    // Unified 3x3 mixable circuit surface chips (Gate, Constant, Button, Indicator can share the same block face!)
    public static final DeferredItem<ChipBlockItem> WIRE_GATE =
            ITEMS.register("wire_gate", () ->
                    new ChipBlockItem(ModBlocks.WIRE_GATE.get(), new Item.Properties(), ChipSlotKind.GATE));

    public static final DeferredItem<ChipBlockItem> CONSTANT_VALUE =
            ITEMS.register("constant_value", () ->
                    new ChipBlockItem(ModBlocks.WIRE_GATE.get(), new Item.Properties(), ChipSlotKind.CONSTANT));

    public static final DeferredItem<ChipBlockItem> WIRE_BUTTON =
            ITEMS.register("wire_button", () ->
                    new ChipBlockItem(ModBlocks.WIRE_GATE.get(), new Item.Properties(), ChipSlotKind.BUTTON));

    public static final DeferredItem<ChipBlockItem> WIRE_INDICATOR =
            ITEMS.register("wire_indicator", () ->
                    new ChipBlockItem(ModBlocks.WIRE_GATE.get(), new Item.Properties(), ChipSlotKind.INDICATOR));

    public static final DeferredItem<ChipBlockItem> CHIP_LABEL_PLATE =
            ITEMS.register("chip_label_plate", () ->
                    new ChipBlockItem(ModBlocks.WIRE_GATE.get(), new Item.Properties(), ChipSlotKind.LABEL_PLATE));

    // Dedicated 3x3 bridge chip blocks
    public static final DeferredItem<ChipBlockItem> REDSTONE_BRIDGE =
            ITEMS.register("redstone_bridge", () ->
                    new ChipBlockItem(ModBlocks.WIRE_GATE.get(), new Item.Properties(), ChipSlotKind.REDSTONE_BRIDGE));

    public static final DeferredItem<ChipBlockItem> WIRE_DISPLAY_TARGET =
            ITEMS.register("wire_display_target", () ->
                    new ChipBlockItem(ModBlocks.WIRE_DISPLAY_TARGET.get(), new Item.Properties()));

    public static final DeferredItem<ChipBlockItem> WIRE_DISPLAY_SOURCE =
            ITEMS.register("wire_display_source", () ->
                    new ChipBlockItem(ModBlocks.WIRE_DISPLAY_SOURCE.get(), new Item.Properties()));

    public static final DeferredItem<ChipBlockItem> WIRE_REDSTONE_LINK =
            ITEMS.register("wire_redstone_link", () ->
                    new ChipBlockItem(ModBlocks.WIRE_REDSTONE_LINK.get(), new Item.Properties()));

    public static final DeferredItem<WireLogisticsBridgeItem> WIRE_LOGISTICS_BRIDGE =
            ITEMS.register("wire_logistics_bridge", () ->
                    new WireLogisticsBridgeItem(ModBlocks.WIRE_LOGISTICS_BRIDGE.get(), new Item.Properties()));

    // Phase 3: Sable sublevel & contraption telemetry sensor (mixable onto any 3x3 WireGateBlock panel)
    public static final DeferredItem<ChipBlockItem> SABLE_VEHICLE_SENSOR =
            ITEMS.register("sable_vehicle_sensor", () ->
                    new ChipBlockItem(ModBlocks.WIRE_GATE.get(), new Item.Properties(), ChipSlotKind.SABLE_VEHICLE_SENSOR));

    // Phase 4: Low-lag telemetry Wire Screen
    public static final DeferredItem<com.exotria.createbrasswire.content.screen.WirePanelBlockItem> WIRE_SCREEN =
            ITEMS.register("wire_screen", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(ModBlocks.WIRE_SCREEN.get(), new Item.Properties()));

    // Priority 3: Interactive 12x12 Bento Wire Touchscreen
    public static final DeferredItem<com.exotria.createbrasswire.content.screen.WirePanelBlockItem> WIRE_TOUCHSCREEN =
            ITEMS.register("wire_touchscreen", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(ModBlocks.WIRE_TOUCHSCREEN.get(), new Item.Properties()));

    // Priority 1: Full-block wireable RGB Lamp / Navigation Beacon
    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRE_RGB_LAMP =
            ITEMS.register("wire_rgb_lamp", () ->
                    new net.minecraft.world.item.BlockItem(ModBlocks.WIRE_RGB_LAMP.get(), new Item.Properties()));

    // Priority 1: Consolidated FX Emitter 3x3 chip (mixable onto any 3x3 WireGateBlock panel)
    public static final DeferredItem<ChipBlockItem> FX_EMITTER =
            ITEMS.register("fx_emitter", () ->
                    new ChipBlockItem(ModBlocks.WIRE_GATE.get(), new Item.Properties(), ChipSlotKind.FX_EMITTER));

    // Priority 3: Decoupled Black-Box Logger 3x3 chip (mixable onto any 3x3 WireGateBlock panel)
    public static final DeferredItem<ChipBlockItem> BLACK_BOX_LOGGER =
            ITEMS.register("black_box_logger", () ->
                    new ChipBlockItem(ModBlocks.WIRE_GATE.get(), new Item.Properties(), ChipSlotKind.BLACK_BOX_LOGGER));

    // Priority 3: Full-Block Cockpit Controls
    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_THROTTLE_LEVER =
            ITEMS.register("brass_throttle_lever", () ->
                    new net.minecraft.world.item.BlockItem(ModBlocks.BRASS_THROTTLE_LEVER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_PANEL_SLIDER =
            ITEMS.register("brass_panel_slider", () ->
                    new net.minecraft.world.item.BlockItem(ModBlocks.BRASS_PANEL_SLIDER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> COCKPIT_BUTTON =
            ITEMS.register("cockpit_button", () ->
                    new net.minecraft.world.item.BlockItem(ModBlocks.COCKPIT_BUTTON.get(), new Item.Properties()));

    // Priority 3: Custom Stylish Seats
    public static final DeferredItem<net.minecraft.world.item.BlockItem> CLAWFOOT_BATHTUB =
            ITEMS.register("clawfoot_bathtub", () ->
                    new net.minecraft.world.item.BlockItem(ModBlocks.CLAWFOOT_BATHTUB.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_CONTAINMENT_POD =
            ITEMS.register("brass_containment_pod", () ->
                    new net.minecraft.world.item.BlockItem(ModBlocks.BRASS_CONTAINMENT_POD.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> AVIATOR_CAPTAIN_CHAIR =
            ITEMS.register("aviator_captain_chair", () ->
                    new net.minecraft.world.item.BlockItem(ModBlocks.AVIATOR_CAPTAIN_CHAIR.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BUCKET_SEAT =
            ITEMS.register("bucket_seat", () ->
                    new net.minecraft.world.item.BlockItem(ModBlocks.BUCKET_SEAT.get(), new Item.Properties()));

    // Priority 3: Create-Native Kinetic Bridges
    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRED_SPEED_REGULATOR =
            ITEMS.register("wired_speed_regulator", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRED_SPEED_REGULATOR.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRED_STEPPER =
            ITEMS.register("wired_stepper", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRED_STEPPER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> PRECISION_SERVO =
            ITEMS.register("precision_servo", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.PRECISION_SERVO.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRED_LINEAR_CONTROLLER =
            ITEMS.register("wired_linear_controller", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRED_LINEAR_CONTROLLER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> HARMONIC_DYNAMO =
            ITEMS.register("harmonic_dynamo", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.HARMONIC_DYNAMO.get(), new Item.Properties()));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantCapacitorItem> RESONANT_CAPACITOR =
            ITEMS.register("resonant_capacitor", () ->
                    new com.exotria.createbrasswire.content.create.ResonantCapacitorItem(new Item.Properties()));

    // Priority 3: Early-Game Gate Math Resource Loops
    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantMaterialItem> RESONANT_SHARD =
            ITEMS.register("resonant_shard", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(new Item.Properties(), false));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantMaterialItem> PRISTINE_RESONANT_SHARD =
            ITEMS.register("pristine_resonant_shard", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(new Item.Properties(), true));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.RawResonantOreItem> RAW_RESONANT_ORE =
            ITEMS.register("raw_resonant_ore", () ->
                    new com.exotria.createbrasswire.content.create.RawResonantOreItem(new Item.Properties().stacksTo(16)));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantMaterialItem> RESONANT_DUST =
            ITEMS.register("resonant_dust", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(new Item.Properties(), false));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> RESONANT_CRYSTAL_CLUSTER =
            ITEMS.register("resonant_crystal_cluster", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.RESONANT_CRYSTAL_CLUSTER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> RESONANT_MILL =
            ITEMS.register("resonant_mill", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.RESONANT_MILL.get(), new Item.Properties()));

    // Priority 3: Brass Punchcard System
    public static final DeferredItem<com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem> BRASS_PUNCHCARD =
            ITEMS.register("brass_punchcard", () ->
                    new com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem(
                            new Item.Properties().stacksTo(16),
                            com.exotria.createbrasswire.core.punchcard.PunchcardData.STANDARD_MAX_SLOTS,
                            false));

    public static final DeferredItem<com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem> HIGH_DENSITY_PUNCHCARD =
            ITEMS.register("high_density_punchcard", () ->
                    new com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem(
                            new Item.Properties().stacksTo(16),
                            com.exotria.createbrasswire.core.punchcard.PunchcardData.HIGH_DENSITY_MAX_SLOTS,
                            true));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_CARD_DECK =
            ITEMS.register("brass_card_deck", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_CARD_DECK.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_PUNCHCARD_CAROUSEL =
            ITEMS.register("brass_punchcard_carousel", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_PUNCHCARD_CAROUSEL.get(), new Item.Properties()));

    // Priority 3: Brass Phonograph / Record Lathe
    public static final DeferredItem<com.exotria.createbrasswire.content.phonograph.ResurfacedVinylDiscItem> RESURFACED_VINYL_DISC =
            ITEMS.register("resurfaced_vinyl_disc", () ->
                    new com.exotria.createbrasswire.content.phonograph.ResurfacedVinylDiscItem(new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_PHONOGRAPH =
            ITEMS.register("brass_phonograph", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_PHONOGRAPH.get(), new Item.Properties()));

    // Priority 3: Quick Manifest & Network Stock Link System
    public static final DeferredItem<net.minecraft.world.item.BlockItem> NETWORK_STOCK_LINK =
            ITEMS.register("network_stock_link", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.NETWORK_STOCK_LINK.get(), new Item.Properties()));

    // Priority 4: Redstone-Silent Contact & Perimeter Sensors
    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_PRESSURE_PLATE =
            ITEMS.register("brass_pressure_plate", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_PRESSURE_PLATE.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_TRIPWIRE_HOOK =
            ITEMS.register("brass_tripwire_hook", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_TRIPWIRE_HOOK.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> SPUN_BRASS_WIRE =
            ITEMS.register("spun_brass_wire", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.SPUN_BRASS_WIRE.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRED_BRASS_RAIL =
            ITEMS.register("wired_brass_rail", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRED_BRASS_RAIL.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_RANGER =
            ITEMS.register("brass_ranger", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_RANGER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_GIMBAL_AIMER =
            ITEMS.register("brass_gimbal_aimer", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_GIMBAL_AIMER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRE_SCULK_SENSOR =
            ITEMS.register("wire_sculk_sensor", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRE_SCULK_SENSOR.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> ELECTROMAGNETIC_DOCKING_COUPLER =
            ITEMS.register("electromagnetic_docking_coupler", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.ELECTROMAGNETIC_DOCKING_COUPLER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRED_BRASS_WINCH =
            ITEMS.register("wired_brass_winch", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRED_BRASS_WINCH.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_LINEAR_THRUSTER =
            ITEMS.register("brass_linear_thruster", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_LINEAR_THRUSTER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_VECTOR_THRUSTER =
            ITEMS.register("brass_vector_thruster", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_VECTOR_THRUSTER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_FLYWHEEL_GYRO =
            ITEMS.register("brass_flywheel_gyro", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_FLYWHEEL_GYRO.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BucketItem> LIQUID_SLIME_BUCKET =
            ITEMS.register("liquid_slime_bucket", () ->
                    new net.minecraft.world.item.BucketItem(
                            ModFluids.LIQUID_SLIME.get(),
                            new Item.Properties().craftRemainder(net.minecraft.world.item.Items.BUCKET).stacksTo(1)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRED_SHIPYARD_NOZZLE =
            ITEMS.register("wired_shipyard_nozzle", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRED_SHIPYARD_NOZZLE.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> PHASE_BLOCK =
            ITEMS.register("phase_block", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.PHASE_BLOCK.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> CREATIVE_LINEAR_THRUSTER =
            ITEMS.register("creative_linear_thruster", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.CREATIVE_LINEAR_THRUSTER.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> CREATIVE_VECTOR_THRUSTER =
            ITEMS.register("creative_vector_thruster", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.CREATIVE_VECTOR_THRUSTER.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> CREATIVE_HOVERBALL =
            ITEMS.register("creative_hoverball", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.CREATIVE_HOVERBALL.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRE_PORTAL =
            ITEMS.register("wire_portal", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRE_PORTAL.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRE_CHUNKLOADER =
            ITEMS.register("wire_chunkloader", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRE_CHUNKLOADER.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> OPTICAL_BRASS_CONDUIT =
            ITEMS.register("optical_brass_conduit", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.OPTICAL_BRASS_CONDUIT.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> RESONANT_CALIBRATOR =
            ITEMS.register("resonant_calibrator", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.RESONANT_CALIBRATOR.get(), new Item.Properties()));

    public static final DeferredItem<Item> CALIBRATED_RESONANT_LENS =
            ITEMS.register("calibrated_resonant_lens", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(
                            new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE), true));

    public static final DeferredItem<Item> INTERDIMENSIONAL_RADIO_CORE =
            ITEMS.register("interdimensional_radio_core", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(
                            new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE), true));

    // Priority 5A: Handheld Field Tools
    public static final DeferredItem<com.exotria.createbrasswire.content.tool.HandheldSignalRadioItem> HANDHELD_SIGNAL_RADIO =
            ITEMS.register("handheld_signal_radio", () ->
                    new com.exotria.createbrasswire.content.tool.HandheldSignalRadioItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<com.exotria.createbrasswire.content.tool.BrassLaserDesignatorItem> BRASS_LASER_DESIGNATOR =
            ITEMS.register("brass_laser_designator", () ->
                    new com.exotria.createbrasswire.content.tool.BrassLaserDesignatorItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<com.exotria.createbrasswire.content.tool.BrassSpectrumAnalyzerItem> BRASS_SPECTRUM_ANALYZER =
            ITEMS.register("brass_spectrum_analyzer", () ->
                    new com.exotria.createbrasswire.content.tool.BrassSpectrumAnalyzerItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRE_SPEAKER =
            ITEMS.register("wire_speaker", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRE_SPEAKER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> INTERDIMENSIONAL_RADIO_RELAY =
            ITEMS.register("interdimensional_radio_relay", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.INTERDIMENSIONAL_RADIO_RELAY.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> MULTIPLEXED_RADIO_MAST =
            ITEMS.register("multiplexed_radio_mast", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.MULTIPLEXED_RADIO_MAST.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> PERSONAL_TRANSCEIVER =
            ITEMS.register("personal_transceiver", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.PERSONAL_TRANSCEIVER.get(), new Item.Properties()));

    public static final DeferredItem<com.exotria.createbrasswire.content.telemetry.BrassTransponderItem> BRASS_TRANSPONDER =
            ITEMS.register("brass_transponder", () ->
                    new com.exotria.createbrasswire.content.telemetry.BrassTransponderItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> HUD_TRANSMITTER =
            ITEMS.register("hud_transmitter", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.HUD_TRANSMITTER.get(), new Item.Properties()));

    public static final DeferredItem<com.exotria.createbrasswire.content.hud.AviatorMonocleItem> AVIATOR_MONOCLE =
            ITEMS.register("aviator_monocle", () ->
                    new com.exotria.createbrasswire.content.hud.AviatorMonocleItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRE_CAMERA =
            ITEMS.register("wire_camera", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRE_CAMERA.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> HOLO_PROJECTOR =
            ITEMS.register("holo_projector", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.HOLO_PROJECTOR.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> PRECISION_ETCHER =
            ITEMS.register("precision_etcher", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.PRECISION_ETCHER.get(), new Item.Properties()));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantMaterialItem> FOULED_CHIP =
            ITEMS.register("fouled_chip", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(new Item.Properties(), false));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> LIGHTNING_HARVESTER =
            ITEMS.register("lightning_harvester", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.LIGHTNING_HARVESTER.get(), new Item.Properties()));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantMaterialItem> BOTTLED_STORM_CHARGE =
            ITEMS.register("bottled_storm_charge", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(new Item.Properties().stacksTo(16), true));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WIRED_ARTICULATED_ARM =
            ITEMS.register("wired_articulated_arm", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WIRED_ARTICULATED_ARM.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> RESONANT_DISH =
            ITEMS.register("resonant_dish", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.RESONANT_DISH.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> SEISMIC_THUMPER =
            ITEMS.register("seismic_thumper", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.SEISMIC_THUMPER.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> MAKERS_CACHE =
            ITEMS.register("makers_cache", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.MAKERS_CACHE.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.RARE)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> HARMONIC_VAULT =
            ITEMS.register("harmonic_vault", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.HARMONIC_VAULT.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> SCULK_STASIS_JAR =
            ITEMS.register("sculk_stasis_jar", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.SCULK_STASIS_JAR.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WARDEN_HEART_JAR =
            ITEMS.register("warden_heart_jar", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.WARDEN_HEART_JAR.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantMaterialItem> SONIC_CHARGE =
            ITEMS.register("sonic_charge", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(new Item.Properties().stacksTo(16), true));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> AUTOMATON_HEAD =
            ITEMS.register("automaton_head", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.AUTOMATON_HEAD.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.RARE)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> REPLICA_AUTOMATON_HEAD =
            ITEMS.register("replica_automaton_head", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.REPLICA_AUTOMATON_HEAD.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> PHASE_STABILIZER =
            ITEMS.register("phase_stabilizer", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.PHASE_STABILIZER.get(), new Item.Properties()));

    public static final DeferredItem<com.exotria.createbrasswire.content.resonance.PhaseShiftHarnessItem> PHASE_SHIFT_HARNESS =
            ITEMS.register("phase_shift_harness", () ->
                    new com.exotria.createbrasswire.content.resonance.PhaseShiftHarnessItem(
                            new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantMaterialItem> PHASE_SHARD =
            ITEMS.register("phase_shard", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(new Item.Properties(), true));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantMaterialItem> HARMONIC_FILAMENT =
            ITEMS.register("harmonic_filament", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(new Item.Properties(), true));

    public static final DeferredItem<com.exotria.createbrasswire.content.create.ResonantMaterialItem> PHASE_CORE =
            ITEMS.register("phase_core", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMaterialItem(
                            new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC), true));

    public static final DeferredItem<com.exotria.createbrasswire.content.sensor.GimbalBarrelItem> GIMBAL_BARREL_FLAK =
            ITEMS.register("gimbal_barrel_flak", () ->
                    new com.exotria.createbrasswire.content.sensor.GimbalBarrelItem(
                            new Item.Properties().stacksTo(1),
                            com.exotria.createbrasswire.core.sensor.GimbalBarrelLogic.BarrelKind.FLAK));

    public static final DeferredItem<com.exotria.createbrasswire.content.sensor.GimbalBarrelItem> GIMBAL_BARREL_SEARCHLIGHT =
            ITEMS.register("gimbal_barrel_searchlight", () ->
                    new com.exotria.createbrasswire.content.sensor.GimbalBarrelItem(
                            new Item.Properties().stacksTo(1),
                            com.exotria.createbrasswire.core.sensor.GimbalBarrelLogic.BarrelKind.SEARCHLIGHT));

    public static final DeferredItem<com.exotria.createbrasswire.content.sensor.GimbalBarrelItem> GIMBAL_BARREL_GRAPPLE =
            ITEMS.register("gimbal_barrel_grapple", () ->
                    new com.exotria.createbrasswire.content.sensor.GimbalBarrelItem(
                            new Item.Properties().stacksTo(1),
                            com.exotria.createbrasswire.core.sensor.GimbalBarrelLogic.BarrelKind.GRAPPLE_NET));

    public static final DeferredItem<com.exotria.createbrasswire.content.sensor.GimbalBarrelItem> GIMBAL_BARREL_EXTINGUISHER =
            ITEMS.register("gimbal_barrel_extinguisher", () ->
                    new com.exotria.createbrasswire.content.sensor.GimbalBarrelItem(
                            new Item.Properties().stacksTo(1),
                            com.exotria.createbrasswire.core.sensor.GimbalBarrelLogic.BarrelKind.EXTINGUISHER));

    public static final DeferredItem<com.exotria.createbrasswire.content.sensor.GimbalBarrelItem> GIMBAL_BARREL_RESONANT =
            ITEMS.register("gimbal_barrel_resonant", () ->
                    new com.exotria.createbrasswire.content.sensor.GimbalBarrelItem(
                            new Item.Properties().stacksTo(1),
                            com.exotria.createbrasswire.core.sensor.GimbalBarrelLogic.BarrelKind.RESONANT_EMITTER));

    public static final DeferredItem<com.exotria.createbrasswire.content.logistics.BrassSignalFlareItem> BRASS_SIGNAL_FLARE =
            ITEMS.register("brass_signal_flare", () ->
                    new com.exotria.createbrasswire.content.logistics.BrassSignalFlareItem(new Item.Properties().stacksTo(16)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_LAUNCH_MORTAR =
            ITEMS.register("brass_launch_mortar", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_LAUNCH_MORTAR.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_RECALL_POD =
            ITEMS.register("brass_recall_pod", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_RECALL_POD.get(), new Item.Properties()));

    public static final DeferredItem<com.exotria.createbrasswire.content.drone.ClockworkDroneItem> CLOCKWORK_DRONE =
            ITEMS.register("clockwork_drone", () ->
                    new com.exotria.createbrasswire.content.drone.ClockworkDroneItem(
                            new Item.Properties().stacksTo(1).fireResistant()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> BRASS_DRONE_DOCK =
            ITEMS.register("brass_drone_dock", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.BRASS_DRONE_DOCK.get(), new Item.Properties()));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> COMPUTER_INTERFACE =
            ITEMS.register("computer_interface", () ->
                    new com.exotria.createbrasswire.content.screen.WirePanelBlockItem(
                            ModBlocks.COMPUTER_INTERFACE.get(), new Item.Properties()));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
