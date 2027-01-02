package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    private ModCreativeTabs() {}

    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CreateBrasswire.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB =
            CREATIVE_TABS.register("brasswire", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.create_brasswire"))
                    .icon(() -> new ItemStack(ModItems.WIRING_TOOL.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModItems.WIRING_TOOL.get());
                        output.accept(ModItems.PRECISION_LENS.get());
                        output.accept(ModItems.BLANK_BRASS_CHIP.get());
                        output.accept(ModItems.BLANK_ELECTRON_CHIP.get());
                        output.accept(ModItems.BLANK_PRECISION_CHIP.get());
                        output.accept(ModItems.WIRE_GATE.get());
                        output.accept(ModItems.CONSTANT_VALUE.get());
                        output.accept(ModItems.WIRE_BUTTON.get());
                        output.accept(ModItems.WIRE_INDICATOR.get());
                        output.accept(ModItems.CHIP_LABEL_PLATE.get());
                        output.accept(ModItems.WIRE_RGB_LAMP.get());
                        output.accept(ModItems.FX_EMITTER.get());
                        output.accept(ModItems.REDSTONE_BRIDGE.get());
                        output.accept(ModItems.WIRE_DISPLAY_TARGET.get());
                        output.accept(ModItems.WIRE_DISPLAY_SOURCE.get());
                        output.accept(ModItems.WIRE_REDSTONE_LINK.get());
                        output.accept(ModItems.WIRE_LOGISTICS_BRIDGE.get());
                        output.accept(ModItems.SABLE_VEHICLE_SENSOR.get());
                        output.accept(ModItems.BLACK_BOX_LOGGER.get());
                        output.accept(ModItems.WIRE_SCREEN.get());
                        output.accept(ModItems.WIRE_TOUCHSCREEN.get());
                        output.accept(ModItems.BRASS_THROTTLE_LEVER.get());
                        output.accept(ModItems.BRASS_PANEL_SLIDER.get());
                        output.accept(ModItems.COCKPIT_BUTTON.get());
                        output.accept(ModItems.CLAWFOOT_BATHTUB.get());
                        output.accept(ModItems.BRASS_CONTAINMENT_POD.get());
                        output.accept(ModItems.AVIATOR_CAPTAIN_CHAIR.get());
                        output.accept(ModItems.BUCKET_SEAT.get());
                        output.accept(ModItems.WIRED_SPEED_REGULATOR.get());
                        output.accept(ModItems.WIRED_STEPPER.get());
                        output.accept(ModItems.PRECISION_SERVO.get());
                        output.accept(ModItems.WIRED_LINEAR_CONTROLLER.get());
                        output.accept(ModItems.HARMONIC_DYNAMO.get());
                        output.accept(ModItems.RESONANT_CAPACITOR.get());
                        output.accept(ModItems.RESONANT_CRYSTAL_CLUSTER.get());
                        output.accept(ModItems.RESONANT_MILL.get());
                        output.accept(ModItems.RAW_RESONANT_ORE.get());
                        output.accept(ModItems.RESONANT_SHARD.get());
                        output.accept(ModItems.PRISTINE_RESONANT_SHARD.get());
                        output.accept(ModItems.RESONANT_DUST.get());
                        output.accept(ModItems.BRASS_PUNCHCARD.get());
                        output.accept(ModItems.HIGH_DENSITY_PUNCHCARD.get());
                        output.accept(ModItems.BRASS_CARD_DECK.get());
                        output.accept(ModItems.BRASS_PUNCHCARD_CAROUSEL.get());
                        output.accept(ModItems.RESURFACED_VINYL_DISC.get());
                        output.accept(ModItems.BRASS_PHONOGRAPH.get());
                        output.accept(ModItems.NETWORK_STOCK_LINK.get());
                        output.accept(ModItems.BRASS_PRESSURE_PLATE.get());
                        output.accept(ModItems.BRASS_TRIPWIRE_HOOK.get());
                        output.accept(ModItems.SPUN_BRASS_WIRE.get());
                        output.accept(ModItems.WIRED_BRASS_RAIL.get());
                        output.accept(ModItems.BRASS_RANGER.get());
                        output.accept(ModItems.BRASS_GIMBAL_AIMER.get());
                        output.accept(ModItems.WIRE_SCULK_SENSOR.get());
                        output.accept(ModItems.ELECTROMAGNETIC_DOCKING_COUPLER.get());
                        output.accept(ModItems.WIRED_BRASS_WINCH.get());
                        output.accept(ModItems.BRASS_LINEAR_THRUSTER.get());
                        output.accept(ModItems.BRASS_VECTOR_THRUSTER.get());
                        output.accept(ModItems.BRASS_FLYWHEEL_GYRO.get());
                        output.accept(ModItems.LIQUID_SLIME_BUCKET.get());
                        output.accept(ModItems.WIRED_SHIPYARD_NOZZLE.get());
                        output.accept(ModItems.PHASE_BLOCK.get());
                        output.accept(ModItems.CREATIVE_LINEAR_THRUSTER.get());
                        output.accept(ModItems.CREATIVE_VECTOR_THRUSTER.get());
                        output.accept(ModItems.CREATIVE_HOVERBALL.get());
                        output.accept(ModItems.WIRE_PORTAL.get());
                        output.accept(ModItems.WIRE_CHUNKLOADER.get());
                        output.accept(ModItems.OPTICAL_BRASS_CONDUIT.get());
                        output.accept(ModItems.RESONANT_CALIBRATOR.get());
                        output.accept(ModItems.CALIBRATED_RESONANT_LENS.get());
                        output.accept(ModItems.INTERDIMENSIONAL_RADIO_CORE.get());
                        output.accept(ModItems.HANDHELD_SIGNAL_RADIO.get());
                        output.accept(ModItems.BRASS_LASER_DESIGNATOR.get());
                        output.accept(ModItems.BRASS_SPECTRUM_ANALYZER.get());
                        output.accept(ModItems.WIRE_SPEAKER.get());
                        output.accept(ModItems.INTERDIMENSIONAL_RADIO_RELAY.get());
                        output.accept(ModItems.MULTIPLEXED_RADIO_MAST.get());
                        output.accept(ModItems.PERSONAL_TRANSCEIVER.get());
                        output.accept(ModItems.BRASS_TRANSPONDER.get());
                        output.accept(ModItems.HUD_TRANSMITTER.get());
                        output.accept(ModItems.AVIATOR_MONOCLE.get());
                        output.accept(ModItems.WIRE_CAMERA.get());
                        output.accept(ModItems.HOLO_PROJECTOR.get());
                        output.accept(ModItems.PRECISION_ETCHER.get());
                        output.accept(ModItems.FOULED_CHIP.get());
                        output.accept(ModItems.LIGHTNING_HARVESTER.get());
                        output.accept(ModItems.BOTTLED_STORM_CHARGE.get());
                        output.accept(ModItems.WIRED_ARTICULATED_ARM.get());
                        output.accept(ModItems.RESONANT_DISH.get());
                        output.accept(ModItems.SEISMIC_THUMPER.get());
                        output.accept(ModItems.MAKERS_CACHE.get());
                        output.accept(ModItems.HARMONIC_VAULT.get());
                        output.accept(ModItems.SCULK_STASIS_JAR.get());
                        output.accept(ModItems.WARDEN_HEART_JAR.get());
                        output.accept(ModItems.SONIC_CHARGE.get());
                        output.accept(ModItems.AUTOMATON_HEAD.get());
                        output.accept(ModItems.REPLICA_AUTOMATON_HEAD.get());
                        output.accept(ModItems.PHASE_STABILIZER.get());
                        output.accept(ModItems.PHASE_SHIFT_HARNESS.get());
                        output.accept(ModItems.PHASE_SHARD.get());
                        output.accept(ModItems.HARMONIC_FILAMENT.get());
                        output.accept(ModItems.PHASE_CORE.get());
                        output.accept(ModItems.GIMBAL_BARREL_FLAK.get());
                        output.accept(ModItems.GIMBAL_BARREL_SEARCHLIGHT.get());
                        output.accept(ModItems.GIMBAL_BARREL_GRAPPLE.get());
                        output.accept(ModItems.GIMBAL_BARREL_EXTINGUISHER.get());
                        output.accept(ModItems.GIMBAL_BARREL_RESONANT.get());
                        output.accept(ModItems.BRASS_SIGNAL_FLARE.get());
                        output.accept(ModItems.BRASS_LAUNCH_MORTAR.get());
                        output.accept(ModItems.BRASS_RECALL_POD.get());
                        output.accept(ModItems.CLOCKWORK_DRONE.get());
                        output.accept(ModItems.BRASS_DRONE_DOCK.get());
                        output.accept(ModItems.COMPUTER_INTERFACE.get());
                    })
                    .build());

    public static void register(IEventBus modBus) {
        CREATIVE_TABS.register(modBus);
    }
}
