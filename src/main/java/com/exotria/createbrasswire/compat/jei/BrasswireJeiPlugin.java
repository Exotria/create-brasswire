package com.exotria.createbrasswire.compat.jei;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.registry.ModItems;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Optional JEI (and EMI-imported) plugin registering detailed Information ("i") pages for
 * every Create: Brasswire chip, bridge, sensor, and tool.
 *
 * <p>Compiled against {@code compileOnly} JEI API; safely ignored by NeoForge if JEI is absent.
 */
@JeiPlugin
public final class BrasswireJeiPlugin implements IModPlugin {

    private static final ResourceLocation PLUGIN_UID =
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_UID;
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        Map<String, Item> items = new LinkedHashMap<>();
        items.put("wiring_tool", ModItems.WIRING_TOOL.get());
        items.put("precision_lens", ModItems.PRECISION_LENS.get());
        items.put("blank_brass_chip", ModItems.BLANK_BRASS_CHIP.get());
        items.put("blank_electron_chip", ModItems.BLANK_ELECTRON_CHIP.get());
        items.put("blank_precision_chip", ModItems.BLANK_PRECISION_CHIP.get());
        items.put("wire_gate", ModItems.WIRE_GATE.get());
        items.put("constant_value", ModItems.CONSTANT_VALUE.get());
        items.put("wire_button", ModItems.WIRE_BUTTON.get());
        items.put("wire_indicator", ModItems.WIRE_INDICATOR.get());
        items.put("redstone_bridge", ModItems.REDSTONE_BRIDGE.get());
        items.put("wire_display_target", ModItems.WIRE_DISPLAY_TARGET.get());
        items.put("wire_display_source", ModItems.WIRE_DISPLAY_SOURCE.get());
        items.put("wire_redstone_link", ModItems.WIRE_REDSTONE_LINK.get());
        items.put("wire_logistics_bridge", ModItems.WIRE_LOGISTICS_BRIDGE.get());
        items.put("sable_vehicle_sensor", ModItems.SABLE_VEHICLE_SENSOR.get());
        items.put("wire_screen", ModItems.WIRE_SCREEN.get());
        items.put("wire_touchscreen", ModItems.WIRE_TOUCHSCREEN.get());
        items.put("fx_emitter", ModItems.FX_EMITTER.get());
        items.put("black_box_logger", ModItems.BLACK_BOX_LOGGER.get());
        items.put("wired_speed_regulator", ModItems.WIRED_SPEED_REGULATOR.get());
        items.put("wired_stepper", ModItems.WIRED_STEPPER.get());
        items.put("precision_servo", ModItems.PRECISION_SERVO.get());
        items.put("wired_linear_controller", ModItems.WIRED_LINEAR_CONTROLLER.get());
        items.put("harmonic_dynamo", ModItems.HARMONIC_DYNAMO.get());
        items.put("resonant_capacitor", ModItems.RESONANT_CAPACITOR.get());
        items.put("resonant_crystal_cluster", ModItems.RESONANT_CRYSTAL_CLUSTER.get());
        items.put("resonant_mill", ModItems.RESONANT_MILL.get());
        items.put("raw_resonant_ore", ModItems.RAW_RESONANT_ORE.get());
        items.put("resonant_shard", ModItems.RESONANT_SHARD.get());
        items.put("pristine_resonant_shard", ModItems.PRISTINE_RESONANT_SHARD.get());
        items.put("resonant_dust", ModItems.RESONANT_DUST.get());
        items.put("brass_punchcard", ModItems.BRASS_PUNCHCARD.get());
        items.put("high_density_punchcard", ModItems.HIGH_DENSITY_PUNCHCARD.get());
        items.put("brass_card_deck", ModItems.BRASS_CARD_DECK.get());
        items.put("brass_punchcard_carousel", ModItems.BRASS_PUNCHCARD_CAROUSEL.get());
        items.put("resurfaced_vinyl_disc", ModItems.RESURFACED_VINYL_DISC.get());
        items.put("brass_phonograph", ModItems.BRASS_PHONOGRAPH.get());
        items.put("network_stock_link", ModItems.NETWORK_STOCK_LINK.get());
        items.put("brass_pressure_plate", ModItems.BRASS_PRESSURE_PLATE.get());
        items.put("brass_tripwire_hook", ModItems.BRASS_TRIPWIRE_HOOK.get());
        items.put("spun_brass_wire", ModItems.SPUN_BRASS_WIRE.get());
        items.put("wired_brass_rail", ModItems.WIRED_BRASS_RAIL.get());
        items.put("brass_ranger", ModItems.BRASS_RANGER.get());
        items.put("brass_gimbal_aimer", ModItems.BRASS_GIMBAL_AIMER.get());
        items.put("wire_sculk_sensor", ModItems.WIRE_SCULK_SENSOR.get());
        items.put("electromagnetic_docking_coupler", ModItems.ELECTROMAGNETIC_DOCKING_COUPLER.get());
        items.put("wired_brass_winch", ModItems.WIRED_BRASS_WINCH.get());
        items.put("brass_linear_thruster", ModItems.BRASS_LINEAR_THRUSTER.get());
        items.put("brass_vector_thruster", ModItems.BRASS_VECTOR_THRUSTER.get());
        items.put("brass_flywheel_gyro", ModItems.BRASS_FLYWHEEL_GYRO.get());
        items.put("liquid_slime_bucket", ModItems.LIQUID_SLIME_BUCKET.get());
        items.put("wired_shipyard_nozzle", ModItems.WIRED_SHIPYARD_NOZZLE.get());
        items.put("phase_block", ModItems.PHASE_BLOCK.get());
        items.put("creative_linear_thruster", ModItems.CREATIVE_LINEAR_THRUSTER.get());
        items.put("creative_vector_thruster", ModItems.CREATIVE_VECTOR_THRUSTER.get());
        items.put("creative_hoverball", ModItems.CREATIVE_HOVERBALL.get());
        items.put("wire_portal", ModItems.WIRE_PORTAL.get());
        items.put("wire_chunkloader", ModItems.WIRE_CHUNKLOADER.get());
        items.put("optical_brass_conduit", ModItems.OPTICAL_BRASS_CONDUIT.get());
        items.put("resonant_calibrator", ModItems.RESONANT_CALIBRATOR.get());
        items.put("calibrated_resonant_lens", ModItems.CALIBRATED_RESONANT_LENS.get());
        items.put("interdimensional_radio_core", ModItems.INTERDIMENSIONAL_RADIO_CORE.get());
        items.put("handheld_signal_radio", ModItems.HANDHELD_SIGNAL_RADIO.get());
        items.put("brass_laser_designator", ModItems.BRASS_LASER_DESIGNATOR.get());
        items.put("brass_spectrum_analyzer", ModItems.BRASS_SPECTRUM_ANALYZER.get());
        items.put("wire_speaker", ModItems.WIRE_SPEAKER.get());
        items.put("interdimensional_radio_relay", ModItems.INTERDIMENSIONAL_RADIO_RELAY.get());
        items.put("multiplexed_radio_mast", ModItems.MULTIPLEXED_RADIO_MAST.get());
        items.put("personal_transceiver", ModItems.PERSONAL_TRANSCEIVER.get());
        items.put("brass_transponder", ModItems.BRASS_TRANSPONDER.get());
        items.put("hud_transmitter", ModItems.HUD_TRANSMITTER.get());
        items.put("aviator_monocle", ModItems.AVIATOR_MONOCLE.get());
        items.put("wire_camera", ModItems.WIRE_CAMERA.get());
        items.put("holo_projector", ModItems.HOLO_PROJECTOR.get());
        items.put("precision_etcher", ModItems.PRECISION_ETCHER.get());
        items.put("fouled_chip", ModItems.FOULED_CHIP.get());
        items.put("lightning_harvester", ModItems.LIGHTNING_HARVESTER.get());
        items.put("bottled_storm_charge", ModItems.BOTTLED_STORM_CHARGE.get());
        items.put("wired_articulated_arm", ModItems.WIRED_ARTICULATED_ARM.get());
        items.put("resonant_dish", ModItems.RESONANT_DISH.get());
        items.put("seismic_thumper", ModItems.SEISMIC_THUMPER.get());
        items.put("makers_cache", ModItems.MAKERS_CACHE.get());
        items.put("harmonic_vault", ModItems.HARMONIC_VAULT.get());
        items.put("sculk_stasis_jar", ModItems.SCULK_STASIS_JAR.get());
        items.put("warden_heart_jar", ModItems.WARDEN_HEART_JAR.get());
        items.put("sonic_charge", ModItems.SONIC_CHARGE.get());
        items.put("automaton_head", ModItems.AUTOMATON_HEAD.get());
        items.put("replica_automaton_head", ModItems.REPLICA_AUTOMATON_HEAD.get());
        items.put("phase_stabilizer", ModItems.PHASE_STABILIZER.get());
        items.put("phase_shift_harness", ModItems.PHASE_SHIFT_HARNESS.get());
        items.put("phase_shard", ModItems.PHASE_SHARD.get());
        items.put("harmonic_filament", ModItems.HARMONIC_FILAMENT.get());
        items.put("phase_core", ModItems.PHASE_CORE.get());
        items.put("gimbal_barrel_flak", ModItems.GIMBAL_BARREL_FLAK.get());
        items.put("gimbal_barrel_searchlight", ModItems.GIMBAL_BARREL_SEARCHLIGHT.get());
        items.put("gimbal_barrel_grapple", ModItems.GIMBAL_BARREL_GRAPPLE.get());
        items.put("gimbal_barrel_extinguisher", ModItems.GIMBAL_BARREL_EXTINGUISHER.get());
        items.put("gimbal_barrel_resonant", ModItems.GIMBAL_BARREL_RESONANT.get());
        items.put("brass_signal_flare", ModItems.BRASS_SIGNAL_FLARE.get());
        items.put("brass_launch_mortar", ModItems.BRASS_LAUNCH_MORTAR.get());
        items.put("brass_recall_pod", ModItems.BRASS_RECALL_POD.get());
        items.put("clockwork_drone", ModItems.CLOCKWORK_DRONE.get());
        items.put("brass_drone_dock", ModItems.BRASS_DRONE_DOCK.get());
        items.put("computer_interface", ModItems.COMPUTER_INTERFACE.get());

        for (Map.Entry<String, Item> entry : items.entrySet()) {
            registration.addIngredientInfo(
                    new ItemStack(entry.getValue()),
                    VanillaTypes.ITEM_STACK,
                    BrasswireItemDocs.buildJeiInfoComponents(entry.getKey())
            );
        }
    }

    @Override
    public void registerGuiHandlers(mezz.jei.api.registration.IGuiHandlerRegistration registration) {
        registration.addGhostIngredientHandler(
                com.exotria.createbrasswire.client.screen.ManifestChipScreen.class,
                new mezz.jei.api.gui.handlers.IGhostIngredientHandler<>() {
                    @Override
                    public <I> java.util.List<Target<I>> getTargetsTyped(
                            com.exotria.createbrasswire.client.screen.ManifestChipScreen screen,
                            mezz.jei.api.ingredients.ITypedIngredient<I> ingredient,
                            boolean doStart
                    ) {
                        if (ingredient.getType() != VanillaTypes.ITEM_STACK) {
                            return java.util.List.of();
                        }
                        ItemStack stack = ingredient.getCastIngredient(VanillaTypes.ITEM_STACK);
                        if (stack == null || stack.isEmpty()) {
                            return java.util.List.of();
                        }
                        net.minecraft.client.renderer.Rect2i area = screen.getJeiSeedTargetArea();
                        return java.util.List.of(new Target<>() {
                            @Override
                            public net.minecraft.client.renderer.Rect2i getArea() {
                                return area;
                            }

                            @Override
                            public void accept(I value) {
                                screen.acceptJeiSeedItem(stack.copy());
                            }
                        });
                    }

                    @Override
                    public void onComplete() {}
                }
        );
    }
}
