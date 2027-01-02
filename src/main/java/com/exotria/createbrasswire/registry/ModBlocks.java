package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.create.WireDisplaySourceBlock;
import com.exotria.createbrasswire.content.create.WireDisplayTargetBlock;
import com.exotria.createbrasswire.content.create.WireLogisticsBridgeBlock;
import com.exotria.createbrasswire.content.create.WireRedstoneLinkBlock;
import com.exotria.createbrasswire.content.gate.WireGateBlock;
import com.exotria.createbrasswire.content.io.ConstantValueBlock;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlock;
import com.exotria.createbrasswire.content.io.WireButtonBlock;
import com.exotria.createbrasswire.content.io.WireIndicatorBlock;
import com.exotria.createbrasswire.content.sable.SableVehicleSensorBlock;
import com.exotria.createbrasswire.content.screen.WireScreenBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    private ModBlocks() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateBrasswire.MOD_ID);

    private static BlockBehaviour.Properties wireProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.GOLD)
                .strength(1.5f, 3.0f)
                .sound(SoundType.COPPER)
                .noOcclusion();
    }

    // Phase 1: Core logic & I/O
    public static final DeferredBlock<WireGateBlock> WIRE_GATE =
            BLOCKS.register("wire_gate", () -> new WireGateBlock(wireProps()));

    public static final DeferredBlock<ConstantValueBlock> CONSTANT_VALUE =
            BLOCKS.register("constant_value", () -> new ConstantValueBlock(wireProps()));

    public static final DeferredBlock<WireButtonBlock> WIRE_BUTTON =
            BLOCKS.register("wire_button", () -> new WireButtonBlock(wireProps()));

    public static final DeferredBlock<WireIndicatorBlock> WIRE_INDICATOR =
            BLOCKS.register("wire_indicator", () -> new WireIndicatorBlock(wireProps()));

    public static final DeferredBlock<RedstoneBridgeBlock> REDSTONE_BRIDGE =
            BLOCKS.register("redstone_bridge", () -> new RedstoneBridgeBlock(wireProps()));

    // Phase 2: Create 6.0 Display Links, Redstone Links & Stock Logistics bridges
    public static final DeferredBlock<WireDisplayTargetBlock> WIRE_DISPLAY_TARGET =
            BLOCKS.register("wire_display_target", () -> new WireDisplayTargetBlock(wireProps()));

    public static final DeferredBlock<WireDisplaySourceBlock> WIRE_DISPLAY_SOURCE =
            BLOCKS.register("wire_display_source", () -> new WireDisplaySourceBlock(wireProps()));

    public static final DeferredBlock<WireRedstoneLinkBlock> WIRE_REDSTONE_LINK =
            BLOCKS.register("wire_redstone_link", () -> new WireRedstoneLinkBlock(wireProps()));

    public static final DeferredBlock<WireLogisticsBridgeBlock> WIRE_LOGISTICS_BRIDGE =
            BLOCKS.register("wire_logistics_bridge", () -> new WireLogisticsBridgeBlock(wireProps()));

    // Phase 3: Sable sublevel & contraption telemetry sensor
    public static final DeferredBlock<SableVehicleSensorBlock> SABLE_VEHICLE_SENSOR =
            BLOCKS.register("sable_vehicle_sensor", () -> new SableVehicleSensorBlock(wireProps()));

    // Phase 4: Low-lag telemetry Wire Screen
    public static final DeferredBlock<WireScreenBlock> WIRE_SCREEN =
            BLOCKS.register("wire_screen", () -> new WireScreenBlock(wireProps()));

    // Priority 3: Interactive 12x12 Bento Wire Touchscreen (Brass CRT & tintable HUD Glass)
    public static final DeferredBlock<com.exotria.createbrasswire.content.screen.WireTouchscreenBlock> WIRE_TOUCHSCREEN =
            BLOCKS.register("wire_touchscreen", () -> new com.exotria.createbrasswire.content.screen.WireTouchscreenBlock(
                    wireProps().noOcclusion()
            ));

    // Priority 1: Full-block wireable RGB Lamp / Navigation Beacon
    public static final DeferredBlock<com.exotria.createbrasswire.content.io.WireRgbLampBlock> WIRE_RGB_LAMP =
            BLOCKS.register("wire_rgb_lamp", () -> new com.exotria.createbrasswire.content.io.WireRgbLampBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.GOLD)
                            .strength(1.5f, 3.0f)
                            .sound(SoundType.GLASS)
                            .lightLevel(state -> state.getValue(com.exotria.createbrasswire.content.io.WireRgbLampBlock.LIGHT_LEVEL))
            ));

    // Priority 1: Consolidated FX Emitter 3x3 chip (Particles, Trail, Tesla Arc)
    public static final DeferredBlock<com.exotria.createbrasswire.content.fx.FxEmitterBlock> FX_EMITTER =
            BLOCKS.register("fx_emitter", () -> new com.exotria.createbrasswire.content.fx.FxEmitterBlock(wireProps()));

    // Priority 3: Full-Block Cockpit Controls
    public static final DeferredBlock<com.exotria.createbrasswire.content.cockpit.BrassThrottleLeverBlock> BRASS_THROTTLE_LEVER =
            BLOCKS.register("brass_throttle_lever", () ->
                    new com.exotria.createbrasswire.content.cockpit.BrassThrottleLeverBlock(wireProps()));

    public static final DeferredBlock<com.exotria.createbrasswire.content.cockpit.BrassPanelSliderBlock> BRASS_PANEL_SLIDER =
            BLOCKS.register("brass_panel_slider", () ->
                    new com.exotria.createbrasswire.content.cockpit.BrassPanelSliderBlock(wireProps()));

    public static final DeferredBlock<com.exotria.createbrasswire.content.cockpit.CockpitButtonBlock> COCKPIT_BUTTON =
            BLOCKS.register("cockpit_button", () ->
                    new com.exotria.createbrasswire.content.cockpit.CockpitButtonBlock(wireProps()));

    // Priority 3: Custom Stylish Seats (Create SeatBlock subclasses)
    private static BlockBehaviour.Properties seatProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.GOLD)
                .strength(2.0f, 4.0f)
                .sound(SoundType.COPPER)
                .noOcclusion();
    }

    public static final DeferredBlock<com.exotria.createbrasswire.content.seat.ClawfootBathtubBlock> CLAWFOOT_BATHTUB =
            BLOCKS.register("clawfoot_bathtub", () ->
                    new com.exotria.createbrasswire.content.seat.ClawfootBathtubBlock(seatProps()));

    public static final DeferredBlock<com.exotria.createbrasswire.content.seat.BrassContainmentPodBlock> BRASS_CONTAINMENT_POD =
            BLOCKS.register("brass_containment_pod", () ->
                    new com.exotria.createbrasswire.content.seat.BrassContainmentPodBlock(seatProps()));

    public static final DeferredBlock<com.exotria.createbrasswire.content.seat.AviatorCaptainChairBlock> AVIATOR_CAPTAIN_CHAIR =
            BLOCKS.register("aviator_captain_chair", () ->
                    new com.exotria.createbrasswire.content.seat.AviatorCaptainChairBlock(seatProps()));

    public static final DeferredBlock<com.exotria.createbrasswire.content.seat.BucketSeatBlock> BUCKET_SEAT =
            BLOCKS.register("bucket_seat", () ->
                    new com.exotria.createbrasswire.content.seat.BucketSeatBlock(seatProps()));

    // Priority 3: Create-Native Kinetic Bridges
    public static final DeferredBlock<com.exotria.createbrasswire.content.create.WiredSpeedRegulatorBlock> WIRED_SPEED_REGULATOR =
            BLOCKS.register("wired_speed_regulator", () ->
                    new com.exotria.createbrasswire.content.create.WiredSpeedRegulatorBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 4.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.create.WiredStepperBlock> WIRED_STEPPER =
            BLOCKS.register("wired_stepper", () ->
                    new com.exotria.createbrasswire.content.create.WiredStepperBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 4.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.create.PrecisionServoBlock> PRECISION_SERVO =
            BLOCKS.register("precision_servo", () ->
                    new com.exotria.createbrasswire.content.create.PrecisionServoBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.METAL)
                                    .strength(3.0f, 6.0f)
                                    .sound(SoundType.NETHERITE_BLOCK)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.create.WiredLinearControllerBlock> WIRED_LINEAR_CONTROLLER =
            BLOCKS.register("wired_linear_controller", () ->
                    new com.exotria.createbrasswire.content.create.WiredLinearControllerBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 4.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.create.HarmonicDynamoBlock> HARMONIC_DYNAMO =
            BLOCKS.register("harmonic_dynamo", () ->
                    new com.exotria.createbrasswire.content.create.HarmonicDynamoBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 6.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                                    .lightLevel(com.exotria.createbrasswire.content.create.HarmonicDynamoBlock::lightLevelForState)
                    ));

    // Priority 3: Early-Game Gate Math Resource Loops
    public static final DeferredBlock<com.exotria.createbrasswire.content.create.ResonantCrystalClusterBlock> RESONANT_CRYSTAL_CLUSTER =
            BLOCKS.register("resonant_crystal_cluster", () ->
                    new com.exotria.createbrasswire.content.create.ResonantCrystalClusterBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_CYAN)
                                    .strength(1.5f, 3.0f)
                                    .sound(SoundType.AMETHYST_CLUSTER)
                                    .noOcclusion()
                                    .lightLevel(com.exotria.createbrasswire.content.create.ResonantCrystalClusterBlock::lightLevelForState)
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.create.ResonantMillBlock> RESONANT_MILL =
            BLOCKS.register("resonant_mill", () ->
                    new com.exotria.createbrasswire.content.create.ResonantMillBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.STONE)
                                    .strength(2.5f, 5.0f)
                                    .sound(SoundType.STONE)
                                    .noOcclusion()
                    ));

    // Priority 3: Brass Punchcard System
    public static final DeferredBlock<com.exotria.createbrasswire.content.punchcard.BrassCardDeckBlock> BRASS_CARD_DECK =
            BLOCKS.register("brass_card_deck", () ->
                    new com.exotria.createbrasswire.content.punchcard.BrassCardDeckBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 4.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlock> BRASS_PUNCHCARD_CAROUSEL =
            BLOCKS.register("brass_punchcard_carousel", () ->
                    new com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 4.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.phonograph.BrassPhonographBlock> BRASS_PHONOGRAPH =
            BLOCKS.register("brass_phonograph", () ->
                    new com.exotria.createbrasswire.content.phonograph.BrassPhonographBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.WOOD)
                                    .strength(2.2f, 4.0f)
                                    .sound(SoundType.WOOD)
                                    .noOcclusion()
                    ));

    // Priority 3: Quick Manifest & Network Stock Link System
    public static final DeferredBlock<com.exotria.createbrasswire.content.logistics.NetworkStockLinkBlock> NETWORK_STOCK_LINK =
            BLOCKS.register("network_stock_link", () ->
                    new com.exotria.createbrasswire.content.logistics.NetworkStockLinkBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 4.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 4: Redstone-Silent Contact & Perimeter Sensors
    public static final DeferredBlock<com.exotria.createbrasswire.content.sensor.BrassPressurePlateBlock> BRASS_PRESSURE_PLATE =
            BLOCKS.register("brass_pressure_plate", () ->
                    new com.exotria.createbrasswire.content.sensor.BrassPressurePlateBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(1.0f, 3.0f)
                                    .sound(SoundType.COPPER)
                                    .noCollission()
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.sensor.BrassTripwireHookBlock> BRASS_TRIPWIRE_HOOK =
            BLOCKS.register("brass_tripwire_hook", () ->
                    new com.exotria.createbrasswire.content.sensor.BrassTripwireHookBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(1.0f, 3.0f)
                                    .sound(SoundType.COPPER)
                                    .noCollission()
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.sensor.SpunBrassWireBlock> SPUN_BRASS_WIRE =
            BLOCKS.register("spun_brass_wire", () ->
                    new com.exotria.createbrasswire.content.sensor.SpunBrassWireBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .instabreak()
                                    .sound(SoundType.CHAIN)
                                    .noCollission()
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.sensor.WiredBrassRailBlock> WIRED_BRASS_RAIL =
            BLOCKS.register("wired_brass_rail", () ->
                    new com.exotria.createbrasswire.content.sensor.WiredBrassRailBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(1.2f, 3.0f)
                                    .sound(SoundType.METAL)
                                    .noCollission()
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.sensor.BrassRangerBlock> BRASS_RANGER =
            BLOCKS.register("brass_ranger", () ->
                    new com.exotria.createbrasswire.content.sensor.BrassRangerBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 5.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.sensor.BrassGimbalAimerBlock> BRASS_GIMBAL_AIMER =
            BLOCKS.register("brass_gimbal_aimer", () ->
                    new com.exotria.createbrasswire.content.sensor.BrassGimbalAimerBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.8f, 6.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.sensor.WireSculkSensorBlock> WIRE_SCULK_SENSOR =
            BLOCKS.register("wire_sculk_sensor", () ->
                    new com.exotria.createbrasswire.content.sensor.WireSculkSensorBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_CYAN)
                                    .strength(2.0f, 4.0f)
                                    .sound(SoundType.SCULK_SENSOR)
                                    .noOcclusion()
                    ));

    // Priority 4: Electromagnetic Docking & Wired Brass Winch
    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.ElectromagneticDockingCouplerBlock> ELECTROMAGNETIC_DOCKING_COUPLER =
            BLOCKS.register("electromagnetic_docking_coupler", () ->
                    new com.exotria.createbrasswire.content.physics.ElectromagneticDockingCouplerBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 6.0f)
                                    .sound(SoundType.COPPER)
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.WiredBrassWinchBlock> WIRED_BRASS_WINCH =
            BLOCKS.register("wired_brass_winch", () ->
                    new com.exotria.createbrasswire.content.physics.WiredBrassWinchBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 5.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 4: Survival-Balanced Wireable Thrusters & Brass Flywheel Gyro
    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.BrassThrusterBlock> BRASS_LINEAR_THRUSTER =
            BLOCKS.register("brass_linear_thruster", () ->
                    new com.exotria.createbrasswire.content.physics.BrassThrusterBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.8f, 6.0f)
                                    .sound(SoundType.COPPER)
                                    .lightLevel(com.exotria.createbrasswire.content.physics.BrassThrusterBlock::lightLevelForState)
                                    .noOcclusion(),
                            false
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.BrassThrusterBlock> BRASS_VECTOR_THRUSTER =
            BLOCKS.register("brass_vector_thruster", () ->
                    new com.exotria.createbrasswire.content.physics.BrassThrusterBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 6.5f)
                                    .sound(SoundType.COPPER)
                                    .lightLevel(com.exotria.createbrasswire.content.physics.BrassThrusterBlock::lightLevelForState)
                                    .noOcclusion(),
                            true
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.BrassFlywheelGyroBlock> BRASS_FLYWHEEL_GYRO =
            BLOCKS.register("brass_flywheel_gyro", () ->
                    new com.exotria.createbrasswire.content.physics.BrassFlywheelGyroBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.2f, 6.5f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<net.minecraft.world.level.block.LiquidBlock> LIQUID_SLIME =
            BLOCKS.register("liquid_slime", () ->
                    new net.minecraft.world.level.block.LiquidBlock(
                            ModFluids.LIQUID_SLIME.get(),
                            BlockBehaviour.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.WATER)
                                    .mapColor(MapColor.COLOR_LIGHT_GREEN)
                                    .noLootTable()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.WiredShipyardNozzleBlock> WIRED_SHIPYARD_NOZZLE =
            BLOCKS.register("wired_shipyard_nozzle", () ->
                    new com.exotria.createbrasswire.content.physics.WiredShipyardNozzleBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 6.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.PhaseBlock> PHASE_BLOCK =
            BLOCKS.register("phase_block", () ->
                    new com.exotria.createbrasswire.content.physics.PhaseBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_CYAN)
                                    .strength(2.4f, 6.0f)
                                    .sound(SoundType.AMETHYST)
                                    .lightLevel(com.exotria.createbrasswire.content.physics.PhaseBlock::lightLevelForState)
                                    .noOcclusion()
                                    .isViewBlocking((state, lvl, pos) -> state.getValue(com.exotria.createbrasswire.content.physics.PhaseBlock.SOLID))
                                    .isSuffocating((state, lvl, pos) -> state.getValue(com.exotria.createbrasswire.content.physics.PhaseBlock.SOLID))
                    ));

    // Priority 4: Admin / Creative-Only Physics, Teleport & Chunkloader Blocks (no survival recipes)
    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.CreativeThrusterBlock> CREATIVE_LINEAR_THRUSTER =
            BLOCKS.register("creative_linear_thruster", () ->
                    new com.exotria.createbrasswire.content.physics.CreativeThrusterBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_PURPLE)
                                    .strength(3.5f, 12.0f)
                                    .sound(SoundType.AMETHYST)
                                    .lightLevel(com.exotria.createbrasswire.content.physics.CreativeThrusterBlock::lightLevelForState)
                                    .noOcclusion(),
                            false
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.CreativeThrusterBlock> CREATIVE_VECTOR_THRUSTER =
            BLOCKS.register("creative_vector_thruster", () ->
                    new com.exotria.createbrasswire.content.physics.CreativeThrusterBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_PURPLE)
                                    .strength(3.5f, 12.0f)
                                    .sound(SoundType.AMETHYST)
                                    .lightLevel(com.exotria.createbrasswire.content.physics.CreativeThrusterBlock::lightLevelForState)
                                    .noOcclusion(),
                            true
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.CreativeHoverballBlock> CREATIVE_HOVERBALL =
            BLOCKS.register("creative_hoverball", () ->
                    new com.exotria.createbrasswire.content.physics.CreativeHoverballBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_PURPLE)
                                    .strength(3.5f, 12.0f)
                                    .sound(SoundType.AMETHYST)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.WirePortalBlock> WIRE_PORTAL =
            BLOCKS.register("wire_portal", () ->
                    new com.exotria.createbrasswire.content.physics.WirePortalBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_PURPLE)
                                    .strength(4.0f, 15.0f)
                                    .sound(SoundType.AMETHYST)
                                    .lightLevel(s -> 7)
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.physics.WireChunkloaderBlock> WIRE_CHUNKLOADER =
            BLOCKS.register("wire_chunkloader", () ->
                    new com.exotria.createbrasswire.content.physics.WireChunkloaderBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_PURPLE)
                                    .strength(4.0f, 15.0f)
                                    .sound(SoundType.AMETHYST)
                                    .lightLevel(com.exotria.createbrasswire.content.physics.WireChunkloaderBlock::lightLevelForState)
                    ));

    // Priority 3 Tier 3: Optical Brass Conduits
    public static final DeferredBlock<com.exotria.createbrasswire.content.bus.OpticalBrassConduitBlock> OPTICAL_BRASS_CONDUIT =
            BLOCKS.register("optical_brass_conduit", () ->
                    new com.exotria.createbrasswire.content.bus.OpticalBrassConduitBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.4f, 5.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.create.ResonantCalibratorBlock> RESONANT_CALIBRATOR =
            BLOCKS.register("resonant_calibrator", () ->
                    new com.exotria.createbrasswire.content.create.ResonantCalibratorBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 6.0f)
                                    .sound(SoundType.COPPER)
                                    .lightLevel(com.exotria.createbrasswire.content.create.ResonantCalibratorBlock::lightLevelForState)
                                    .noOcclusion()
                    ));

    // Priority 5A: Multi-Purpose Brass Speaker / Klaxon
    public static final DeferredBlock<com.exotria.createbrasswire.content.acoustic.WireSpeakerBlock> WIRE_SPEAKER =
            BLOCKS.register("wire_speaker", () ->
                    new com.exotria.createbrasswire.content.acoustic.WireSpeakerBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.4f, 5.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 5A: Advanced Wireless Upgrades
    public static final DeferredBlock<com.exotria.createbrasswire.content.wireless.InterdimensionalRadioRelayBlock> INTERDIMENSIONAL_RADIO_RELAY =
            BLOCKS.register("interdimensional_radio_relay", () ->
                    new com.exotria.createbrasswire.content.wireless.InterdimensionalRadioRelayBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_PURPLE)
                                    .strength(3.0f, 7.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.wireless.MultiplexedRadioMastBlock> MULTIPLEXED_RADIO_MAST =
            BLOCKS.register("multiplexed_radio_mast", () ->
                    new com.exotria.createbrasswire.content.wireless.MultiplexedRadioMastBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.8f, 6.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 5A: Player Telemetry Link
    public static final DeferredBlock<com.exotria.createbrasswire.content.telemetry.PersonalTransceiverBlock> PERSONAL_TRANSCEIVER =
            BLOCKS.register("personal_transceiver", () ->
                    new com.exotria.createbrasswire.content.telemetry.PersonalTransceiverBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 6.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 5A: Wired HUD
    public static final DeferredBlock<com.exotria.createbrasswire.content.hud.HudTransmitterBlock> HUD_TRANSMITTER =
            BLOCKS.register("hud_transmitter", () ->
                    new com.exotria.createbrasswire.content.hud.HudTransmitterBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.4f, 5.5f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 5A: Wired Camera & Periscope
    public static final DeferredBlock<com.exotria.createbrasswire.content.camera.WireCameraBlock> WIRE_CAMERA =
            BLOCKS.register("wire_camera", () ->
                    new com.exotria.createbrasswire.content.camera.WireCameraBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.4f, 5.5f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 5A: Brass Hologram Emitter & Topographic Holo-Table
    public static final DeferredBlock<com.exotria.createbrasswire.content.holo.HoloProjectorBlock> HOLO_PROJECTOR =
            BLOCKS.register("holo_projector", () ->
                    new com.exotria.createbrasswire.content.holo.HoloProjectorBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 6.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 3 Tier 3: Precision Etcher
    public static final DeferredBlock<com.exotria.createbrasswire.content.ic.PrecisionEtcherBlock> PRECISION_ETCHER =
            BLOCKS.register("precision_etcher", () ->
                    new com.exotria.createbrasswire.content.ic.PrecisionEtcherBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 6.5f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 6: Atmospheric Lightning Harvester & Storm Battery
    public static final DeferredBlock<com.exotria.createbrasswire.content.weather.LightningHarvesterBlock> LIGHTNING_HARVESTER =
            BLOCKS.register("lightning_harvester", () ->
                    new com.exotria.createbrasswire.content.weather.LightningHarvesterBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.8f, 7.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 3: Wired Articulated Arm
    public static final DeferredBlock<com.exotria.createbrasswire.content.arm.WiredArticulatedArmBlock> WIRED_ARTICULATED_ARM =
            BLOCKS.register("wired_articulated_arm", () ->
                    new com.exotria.createbrasswire.content.arm.WiredArticulatedArmBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 7.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 5B: Resonant Dish & Brass Seismic Thumper
    public static final DeferredBlock<com.exotria.createbrasswire.content.resonance.ResonantDishBlock> RESONANT_DISH =
            BLOCKS.register("resonant_dish", () ->
                    new com.exotria.createbrasswire.content.resonance.ResonantDishBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.8f, 6.5f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.resonance.SeismicThumperBlock> SEISMIC_THUMPER =
            BLOCKS.register("seismic_thumper", () ->
                    new com.exotria.createbrasswire.content.resonance.SeismicThumperBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 7.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    // Priority 5B: Makers Supply Cache & Harmonic Vault
    public static final DeferredBlock<com.exotria.createbrasswire.content.resonance.MakersCacheBlock> MAKERS_CACHE =
            BLOCKS.register("makers_cache", () ->
                    new com.exotria.createbrasswire.content.resonance.MakersCacheBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(5.0f, 12.0f)
                                    .sound(SoundType.COPPER)
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.resonance.HarmonicVaultBlock> HARMONIC_VAULT =
            BLOCKS.register("harmonic_vault", () ->
                    new com.exotria.createbrasswire.content.resonance.HarmonicVaultBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_PURPLE)
                                    .strength(8.0f, 20.0f)
                                    .sound(SoundType.COPPER)
                    ));

    // Priority 5B: Two-Stage Warden Acoustic Containment & 1x1 Warden Heart Jar
    public static final DeferredBlock<com.exotria.createbrasswire.content.resonance.SculkStasisJarBlock> SCULK_STASIS_JAR =
            BLOCKS.register("sculk_stasis_jar", () ->
                    new com.exotria.createbrasswire.content.resonance.SculkStasisJarBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_CYAN)
                                    .strength(3.0f, 8.0f)
                                    .sound(SoundType.GLASS)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.resonance.WardenHeartJarBlock> WARDEN_HEART_JAR =
            BLOCKS.register("warden_heart_jar", () ->
                    new com.exotria.createbrasswire.content.resonance.WardenHeartJarBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_CYAN)
                                    .strength(4.0f, 12.0f)
                                    .sound(SoundType.SCULK_CATALYST)
                                    .lightLevel(s -> s.getValue(com.exotria.createbrasswire.content.resonance.WardenHeartJarBlock.PULSING) ? 10 : 4)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.companion.AutomatonHeadBlock> AUTOMATON_HEAD =
            BLOCKS.register("automaton_head", () ->
                    new com.exotria.createbrasswire.content.companion.AutomatonHeadBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 8.0f)
                                    .sound(SoundType.COPPER)
                                    .lightLevel(s -> s.getValue(com.exotria.createbrasswire.content.companion.AutomatonHeadBlock.LIT) ? 8 : 0)
                                    .noOcclusion(),
                            false
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.companion.AutomatonHeadBlock> REPLICA_AUTOMATON_HEAD =
            BLOCKS.register("replica_automaton_head", () ->
                    new com.exotria.createbrasswire.content.companion.AutomatonHeadBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(2.5f, 6.0f)
                                    .sound(SoundType.COPPER)
                                    .lightLevel(s -> s.getValue(com.exotria.createbrasswire.content.companion.AutomatonHeadBlock.LIT) ? 8 : 0)
                                    .noOcclusion(),
                            true
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.resonance.PhaseStabilizerBlock> PHASE_STABILIZER =
            BLOCKS.register("phase_stabilizer", () ->
                    new com.exotria.createbrasswire.content.resonance.PhaseStabilizerBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(4.0f, 12.0f)
                                    .sound(SoundType.COPPER)
                                    .lightLevel(s -> s.getValue(com.exotria.createbrasswire.content.resonance.PhaseStabilizerBlock.ACTIVE) ? 12 : 2)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.logistics.BrassLaunchMortarBlock> BRASS_LAUNCH_MORTAR =
            BLOCKS.register("brass_launch_mortar", () ->
                    new com.exotria.createbrasswire.content.logistics.BrassLaunchMortarBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.5f, 9.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.logistics.BrassRecallPodBlock> BRASS_RECALL_POD =
            BLOCKS.register("brass_recall_pod", () ->
                    new com.exotria.createbrasswire.content.logistics.BrassRecallPodBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_CYAN)
                                    .strength(4.0f, 12.0f)
                                    .sound(SoundType.COPPER)
                                    .lightLevel(s -> 6)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.drone.BrassDroneDockBlock> BRASS_DRONE_DOCK =
            BLOCKS.register("brass_drone_dock", () ->
                    new com.exotria.createbrasswire.content.drone.BrassDroneDockBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.GOLD)
                                    .strength(3.0f, 8.0f)
                                    .sound(SoundType.COPPER)
                                    .noOcclusion()
                    ));

    public static final DeferredBlock<com.exotria.createbrasswire.content.compat.ComputerInterfaceBlock> COMPUTER_INTERFACE =
            BLOCKS.register("computer_interface", () ->
                    new com.exotria.createbrasswire.content.compat.ComputerInterfaceBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.METAL)
                                    .strength(3.0f, 8.0f)
                                    .sound(SoundType.COPPER)
                    ));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }
}
