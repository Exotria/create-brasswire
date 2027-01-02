package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.create.WireDisplaySourceBlockEntity;
import com.exotria.createbrasswire.content.create.WireDisplayTargetBlockEntity;
import com.exotria.createbrasswire.content.create.WireLogisticsBridgeBlockEntity;
import com.exotria.createbrasswire.content.create.WireRedstoneLinkBlockEntity;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.io.ConstantValueBlockEntity;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.content.io.WireButtonBlockEntity;
import com.exotria.createbrasswire.content.io.WireIndicatorBlockEntity;
import com.exotria.createbrasswire.content.sable.SableVehicleSensorBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    private ModBlockEntities() {}

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreateBrasswire.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WireGateBlockEntity>> WIRE_GATE =
            BLOCK_ENTITIES.register("wire_gate", () ->
                    BlockEntityType.Builder.of(WireGateBlockEntity::new, ModBlocks.WIRE_GATE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ConstantValueBlockEntity>> CONSTANT_VALUE =
            BLOCK_ENTITIES.register("constant_value", () ->
                    BlockEntityType.Builder.of(ConstantValueBlockEntity::new, ModBlocks.CONSTANT_VALUE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WireButtonBlockEntity>> WIRE_BUTTON =
            BLOCK_ENTITIES.register("wire_button", () ->
                    BlockEntityType.Builder.of(WireButtonBlockEntity::new, ModBlocks.WIRE_BUTTON.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WireIndicatorBlockEntity>> WIRE_INDICATOR =
            BLOCK_ENTITIES.register("wire_indicator", () ->
                    BlockEntityType.Builder.of(WireIndicatorBlockEntity::new, ModBlocks.WIRE_INDICATOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RedstoneBridgeBlockEntity>> REDSTONE_BRIDGE =
            BLOCK_ENTITIES.register("redstone_bridge", () ->
                    BlockEntityType.Builder.of(RedstoneBridgeBlockEntity::new, ModBlocks.REDSTONE_BRIDGE.get()).build(null));

    // Phase 2: Create 6.0 bridges
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WireDisplayTargetBlockEntity>> WIRE_DISPLAY_TARGET =
            BLOCK_ENTITIES.register("wire_display_target", () ->
                    BlockEntityType.Builder.of(WireDisplayTargetBlockEntity::new, ModBlocks.WIRE_DISPLAY_TARGET.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WireDisplaySourceBlockEntity>> WIRE_DISPLAY_SOURCE =
            BLOCK_ENTITIES.register("wire_display_source", () ->
                    BlockEntityType.Builder.of(WireDisplaySourceBlockEntity::new, ModBlocks.WIRE_DISPLAY_SOURCE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WireRedstoneLinkBlockEntity>> WIRE_REDSTONE_LINK =
            BLOCK_ENTITIES.register("wire_redstone_link", () ->
                    BlockEntityType.Builder.of(WireRedstoneLinkBlockEntity::new, ModBlocks.WIRE_REDSTONE_LINK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WireLogisticsBridgeBlockEntity>> WIRE_LOGISTICS_BRIDGE =
            BLOCK_ENTITIES.register("wire_logistics_bridge", () ->
                    BlockEntityType.Builder.of(WireLogisticsBridgeBlockEntity::new, ModBlocks.WIRE_LOGISTICS_BRIDGE.get()).build(null));

    // Phase 3: Sable sublevel & contraption telemetry sensor
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SableVehicleSensorBlockEntity>> SABLE_VEHICLE_SENSOR =
            BLOCK_ENTITIES.register("sable_vehicle_sensor", () ->
                    BlockEntityType.Builder.of(SableVehicleSensorBlockEntity::new, ModBlocks.SABLE_VEHICLE_SENSOR.get()).build(null));

    // Phase 4: Low-lag telemetry Wire Screen
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.screen.WireScreenBlockEntity>> WIRE_SCREEN =
            BLOCK_ENTITIES.register("wire_screen", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.screen.WireScreenBlockEntity::new,
                            ModBlocks.WIRE_SCREEN.get()
                    ).build(null));

    // Priority 3: Interactive 12x12 Bento Wire Touchscreen
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity>> WIRE_TOUCHSCREEN =
            BLOCK_ENTITIES.register("wire_touchscreen", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity::new,
                            ModBlocks.WIRE_TOUCHSCREEN.get()
                    ).build(null));

    // Priority 1: Full-block wireable RGB Lamp / Navigation Beacon
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.io.WireRgbLampBlockEntity>> WIRE_RGB_LAMP =
            BLOCK_ENTITIES.register("wire_rgb_lamp", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.io.WireRgbLampBlockEntity::new,
                            ModBlocks.WIRE_RGB_LAMP.get()
                    ).build(null));

    // Priority 1: Consolidated FX Emitter 3x3 chip
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.fx.FxEmitterBlockEntity>> FX_EMITTER =
            BLOCK_ENTITIES.register("fx_emitter", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.fx.FxEmitterBlockEntity::new,
                            ModBlocks.FX_EMITTER.get()
                    ).build(null));

    // Priority 3: Full-Block Cockpit Controls
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.cockpit.BrassThrottleLeverBlockEntity>> BRASS_THROTTLE_LEVER =
            BLOCK_ENTITIES.register("brass_throttle_lever", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.cockpit.BrassThrottleLeverBlockEntity::new,
                            ModBlocks.BRASS_THROTTLE_LEVER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.cockpit.BrassPanelSliderBlockEntity>> BRASS_PANEL_SLIDER =
            BLOCK_ENTITIES.register("brass_panel_slider", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.cockpit.BrassPanelSliderBlockEntity::new,
                            ModBlocks.BRASS_PANEL_SLIDER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.cockpit.CockpitButtonBlockEntity>> COCKPIT_BUTTON =
            BLOCK_ENTITIES.register("cockpit_button", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.cockpit.CockpitButtonBlockEntity::new,
                            ModBlocks.COCKPIT_BUTTON.get()
                    ).build(null));

    // Priority 3: Create-Native Kinetic Bridges
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.create.WiredSpeedRegulatorBlockEntity>> WIRED_SPEED_REGULATOR =
            BLOCK_ENTITIES.register("wired_speed_regulator", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.create.WiredSpeedRegulatorBlockEntity::new,
                            ModBlocks.WIRED_SPEED_REGULATOR.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.create.WiredStepperBlockEntity>> WIRED_STEPPER =
            BLOCK_ENTITIES.register("wired_stepper", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.create.WiredStepperBlockEntity::new,
                            ModBlocks.WIRED_STEPPER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.create.PrecisionServoBlockEntity>> PRECISION_SERVO =
            BLOCK_ENTITIES.register("precision_servo", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.create.PrecisionServoBlockEntity::new,
                            ModBlocks.PRECISION_SERVO.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.create.WiredLinearControllerBlockEntity>> WIRED_LINEAR_CONTROLLER =
            BLOCK_ENTITIES.register("wired_linear_controller", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.create.WiredLinearControllerBlockEntity::new,
                            ModBlocks.WIRED_LINEAR_CONTROLLER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.create.HarmonicDynamoBlockEntity>> HARMONIC_DYNAMO =
            BLOCK_ENTITIES.register("harmonic_dynamo", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.create.HarmonicDynamoBlockEntity::new,
                            ModBlocks.HARMONIC_DYNAMO.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.create.ResonantCrystalClusterBlockEntity>> RESONANT_CRYSTAL_CLUSTER =
            BLOCK_ENTITIES.register("resonant_crystal_cluster", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.create.ResonantCrystalClusterBlockEntity::new,
                            ModBlocks.RESONANT_CRYSTAL_CLUSTER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.create.ResonantMillBlockEntity>> RESONANT_MILL =
            BLOCK_ENTITIES.register("resonant_mill", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.create.ResonantMillBlockEntity::new,
                            ModBlocks.RESONANT_MILL.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.punchcard.BrassCardDeckBlockEntity>> BRASS_CARD_DECK =
            BLOCK_ENTITIES.register("brass_card_deck", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.punchcard.BrassCardDeckBlockEntity::new,
                            ModBlocks.BRASS_CARD_DECK.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlockEntity>> BRASS_PUNCHCARD_CAROUSEL =
            BLOCK_ENTITIES.register("brass_punchcard_carousel", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlockEntity::new,
                            ModBlocks.BRASS_PUNCHCARD_CAROUSEL.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.phonograph.BrassPhonographBlockEntity>> BRASS_PHONOGRAPH =
            BLOCK_ENTITIES.register("brass_phonograph", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.phonograph.BrassPhonographBlockEntity::new,
                            ModBlocks.BRASS_PHONOGRAPH.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.logistics.NetworkStockLinkBlockEntity>> NETWORK_STOCK_LINK =
            BLOCK_ENTITIES.register("network_stock_link", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.logistics.NetworkStockLinkBlockEntity::new,
                            ModBlocks.NETWORK_STOCK_LINK.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.sensor.BrassPressurePlateBlockEntity>> BRASS_PRESSURE_PLATE =
            BLOCK_ENTITIES.register("brass_pressure_plate", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.sensor.BrassPressurePlateBlockEntity::new,
                            ModBlocks.BRASS_PRESSURE_PLATE.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.sensor.BrassTripwireHookBlockEntity>> BRASS_TRIPWIRE_HOOK =
            BLOCK_ENTITIES.register("brass_tripwire_hook", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.sensor.BrassTripwireHookBlockEntity::new,
                            ModBlocks.BRASS_TRIPWIRE_HOOK.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.sensor.WiredBrassRailBlockEntity>> WIRED_BRASS_RAIL =
            BLOCK_ENTITIES.register("wired_brass_rail", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.sensor.WiredBrassRailBlockEntity::new,
                            ModBlocks.WIRED_BRASS_RAIL.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.sensor.BrassRangerBlockEntity>> BRASS_RANGER =
            BLOCK_ENTITIES.register("brass_ranger", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.sensor.BrassRangerBlockEntity::new,
                            ModBlocks.BRASS_RANGER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.sensor.BrassGimbalAimerBlockEntity>> BRASS_GIMBAL_AIMER =
            BLOCK_ENTITIES.register("brass_gimbal_aimer", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.sensor.BrassGimbalAimerBlockEntity::new,
                            ModBlocks.BRASS_GIMBAL_AIMER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.sensor.WireSculkSensorBlockEntity>> WIRE_SCULK_SENSOR =
            BLOCK_ENTITIES.register("wire_sculk_sensor", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.sensor.WireSculkSensorBlockEntity::new,
                            ModBlocks.WIRE_SCULK_SENSOR.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.ElectromagneticDockingCouplerBlockEntity>> ELECTROMAGNETIC_DOCKING_COUPLER =
            BLOCK_ENTITIES.register("electromagnetic_docking_coupler", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.ElectromagneticDockingCouplerBlockEntity::new,
                            ModBlocks.ELECTROMAGNETIC_DOCKING_COUPLER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.WiredBrassWinchBlockEntity>> WIRED_BRASS_WINCH =
            BLOCK_ENTITIES.register("wired_brass_winch", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.WiredBrassWinchBlockEntity::new,
                            ModBlocks.WIRED_BRASS_WINCH.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.BrassThrusterBlockEntity>> BRASS_LINEAR_THRUSTER =
            BLOCK_ENTITIES.register("brass_linear_thruster", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.BrassThrusterBlockEntity::createLinear,
                            ModBlocks.BRASS_LINEAR_THRUSTER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.BrassThrusterBlockEntity>> BRASS_VECTOR_THRUSTER =
            BLOCK_ENTITIES.register("brass_vector_thruster", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.BrassThrusterBlockEntity::createVector,
                            ModBlocks.BRASS_VECTOR_THRUSTER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.BrassFlywheelGyroBlockEntity>> BRASS_FLYWHEEL_GYRO =
            BLOCK_ENTITIES.register("brass_flywheel_gyro", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.BrassFlywheelGyroBlockEntity::new,
                            ModBlocks.BRASS_FLYWHEEL_GYRO.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.WiredShipyardNozzleBlockEntity>> WIRED_SHIPYARD_NOZZLE =
            BLOCK_ENTITIES.register("wired_shipyard_nozzle", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.WiredShipyardNozzleBlockEntity::new,
                            ModBlocks.WIRED_SHIPYARD_NOZZLE.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.PhaseBlockEntity>> PHASE_BLOCK =
            BLOCK_ENTITIES.register("phase_block", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.PhaseBlockEntity::new,
                            ModBlocks.PHASE_BLOCK.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.CreativeThrusterBlockEntity>> CREATIVE_LINEAR_THRUSTER =
            BLOCK_ENTITIES.register("creative_linear_thruster", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.CreativeThrusterBlockEntity::createLinear,
                            ModBlocks.CREATIVE_LINEAR_THRUSTER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.CreativeThrusterBlockEntity>> CREATIVE_VECTOR_THRUSTER =
            BLOCK_ENTITIES.register("creative_vector_thruster", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.CreativeThrusterBlockEntity::createVector,
                            ModBlocks.CREATIVE_VECTOR_THRUSTER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.CreativeHoverballBlockEntity>> CREATIVE_HOVERBALL =
            BLOCK_ENTITIES.register("creative_hoverball", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.CreativeHoverballBlockEntity::new,
                            ModBlocks.CREATIVE_HOVERBALL.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.WirePortalBlockEntity>> WIRE_PORTAL =
            BLOCK_ENTITIES.register("wire_portal", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.WirePortalBlockEntity::new,
                            ModBlocks.WIRE_PORTAL.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.physics.WireChunkloaderBlockEntity>> WIRE_CHUNKLOADER =
            BLOCK_ENTITIES.register("wire_chunkloader", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.physics.WireChunkloaderBlockEntity::new,
                            ModBlocks.WIRE_CHUNKLOADER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.bus.OpticalBrassConduitBlockEntity>> OPTICAL_BRASS_CONDUIT =
            BLOCK_ENTITIES.register("optical_brass_conduit", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.bus.OpticalBrassConduitBlockEntity::new,
                            ModBlocks.OPTICAL_BRASS_CONDUIT.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.create.ResonantCalibratorBlockEntity>> RESONANT_CALIBRATOR =
            BLOCK_ENTITIES.register("resonant_calibrator", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.create.ResonantCalibratorBlockEntity::new,
                            ModBlocks.RESONANT_CALIBRATOR.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.acoustic.WireSpeakerBlockEntity>> WIRE_SPEAKER =
            BLOCK_ENTITIES.register("wire_speaker", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.acoustic.WireSpeakerBlockEntity::new,
                            ModBlocks.WIRE_SPEAKER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.wireless.InterdimensionalRadioRelayBlockEntity>> INTERDIMENSIONAL_RADIO_RELAY =
            BLOCK_ENTITIES.register("interdimensional_radio_relay", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.wireless.InterdimensionalRadioRelayBlockEntity::new,
                            ModBlocks.INTERDIMENSIONAL_RADIO_RELAY.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.wireless.MultiplexedRadioMastBlockEntity>> MULTIPLEXED_RADIO_MAST =
            BLOCK_ENTITIES.register("multiplexed_radio_mast", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.wireless.MultiplexedRadioMastBlockEntity::new,
                            ModBlocks.MULTIPLEXED_RADIO_MAST.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.telemetry.PersonalTransceiverBlockEntity>> PERSONAL_TRANSCEIVER =
            BLOCK_ENTITIES.register("personal_transceiver", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.telemetry.PersonalTransceiverBlockEntity::new,
                            ModBlocks.PERSONAL_TRANSCEIVER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.hud.HudTransmitterBlockEntity>> HUD_TRANSMITTER =
            BLOCK_ENTITIES.register("hud_transmitter", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.hud.HudTransmitterBlockEntity::new,
                            ModBlocks.HUD_TRANSMITTER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.camera.WireCameraBlockEntity>> WIRE_CAMERA =
            BLOCK_ENTITIES.register("wire_camera", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.camera.WireCameraBlockEntity::new,
                            ModBlocks.WIRE_CAMERA.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.holo.HoloProjectorBlockEntity>> HOLO_PROJECTOR =
            BLOCK_ENTITIES.register("holo_projector", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.holo.HoloProjectorBlockEntity::new,
                            ModBlocks.HOLO_PROJECTOR.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.ic.PrecisionEtcherBlockEntity>> PRECISION_ETCHER =
            BLOCK_ENTITIES.register("precision_etcher", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.ic.PrecisionEtcherBlockEntity::new,
                            ModBlocks.PRECISION_ETCHER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.weather.LightningHarvesterBlockEntity>> LIGHTNING_HARVESTER =
            BLOCK_ENTITIES.register("lightning_harvester", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.weather.LightningHarvesterBlockEntity::new,
                            ModBlocks.LIGHTNING_HARVESTER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.arm.WiredArticulatedArmBlockEntity>> WIRED_ARTICULATED_ARM =
            BLOCK_ENTITIES.register("wired_articulated_arm", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.arm.WiredArticulatedArmBlockEntity::new,
                            ModBlocks.WIRED_ARTICULATED_ARM.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.resonance.ResonantDishBlockEntity>> RESONANT_DISH =
            BLOCK_ENTITIES.register("resonant_dish", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.resonance.ResonantDishBlockEntity::new,
                            ModBlocks.RESONANT_DISH.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.resonance.SeismicThumperBlockEntity>> SEISMIC_THUMPER =
            BLOCK_ENTITIES.register("seismic_thumper", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.resonance.SeismicThumperBlockEntity::new,
                            ModBlocks.SEISMIC_THUMPER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.resonance.MakersCacheBlockEntity>> MAKERS_CACHE =
            BLOCK_ENTITIES.register("makers_cache", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.resonance.MakersCacheBlockEntity::new,
                            ModBlocks.MAKERS_CACHE.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.resonance.HarmonicVaultBlockEntity>> HARMONIC_VAULT =
            BLOCK_ENTITIES.register("harmonic_vault", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.resonance.HarmonicVaultBlockEntity::new,
                            ModBlocks.HARMONIC_VAULT.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.resonance.SculkStasisJarBlockEntity>> SCULK_STASIS_JAR =
            BLOCK_ENTITIES.register("sculk_stasis_jar", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.resonance.SculkStasisJarBlockEntity::new,
                            ModBlocks.SCULK_STASIS_JAR.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.resonance.WardenHeartJarBlockEntity>> WARDEN_HEART_JAR =
            BLOCK_ENTITIES.register("warden_heart_jar", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.resonance.WardenHeartJarBlockEntity::new,
                            ModBlocks.WARDEN_HEART_JAR.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.companion.AutomatonHeadBlockEntity>> AUTOMATON_HEAD =
            BLOCK_ENTITIES.register("automaton_head", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.companion.AutomatonHeadBlockEntity::new,
                            ModBlocks.AUTOMATON_HEAD.get(),
                            ModBlocks.REPLICA_AUTOMATON_HEAD.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.resonance.PhaseStabilizerBlockEntity>> PHASE_STABILIZER =
            BLOCK_ENTITIES.register("phase_stabilizer", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.resonance.PhaseStabilizerBlockEntity::new,
                            ModBlocks.PHASE_STABILIZER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.logistics.BrassLaunchMortarBlockEntity>> BRASS_LAUNCH_MORTAR =
            BLOCK_ENTITIES.register("brass_launch_mortar", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.logistics.BrassLaunchMortarBlockEntity::new,
                            ModBlocks.BRASS_LAUNCH_MORTAR.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.logistics.BrassRecallPodBlockEntity>> BRASS_RECALL_POD =
            BLOCK_ENTITIES.register("brass_recall_pod", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.logistics.BrassRecallPodBlockEntity::new,
                            ModBlocks.BRASS_RECALL_POD.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.drone.BrassDroneDockBlockEntity>> BRASS_DRONE_DOCK =
            BLOCK_ENTITIES.register("brass_drone_dock", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.drone.BrassDroneDockBlockEntity::new,
                            ModBlocks.BRASS_DRONE_DOCK.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.exotria.createbrasswire.content.compat.ComputerInterfaceBlockEntity>> COMPUTER_INTERFACE =
            BLOCK_ENTITIES.register("computer_interface", () ->
                    BlockEntityType.Builder.of(
                            com.exotria.createbrasswire.content.compat.ComputerInterfaceBlockEntity::new,
                            ModBlocks.COMPUTER_INTERFACE.get()
                    ).build(null));

    public static void register(IEventBus modBus) {
        BLOCK_ENTITIES.register(modBus);
    }
}
