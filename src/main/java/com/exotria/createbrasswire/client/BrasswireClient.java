package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.client.hud.BrasswireHudOverlay;
import com.exotria.createbrasswire.client.hud.LiveInspectState;
import com.exotria.createbrasswire.client.render.BrasswirePartialModels;
import com.exotria.createbrasswire.client.render.ChipGridBakedModel;
import com.exotria.createbrasswire.client.render.ClientWireRegistry;
import com.exotria.createbrasswire.client.render.PidNeedleVisual;
import com.exotria.createbrasswire.client.render.WireGateNeedleRenderer;
import com.exotria.createbrasswire.client.render.WireLevelRenderer;
import com.exotria.createbrasswire.client.render.WireScreenRenderer;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.Map;

/**
 * Client-side event registration for dynamic 3x3 chip baked models, Flywheel PID error needles,
 * Wire Screen BER, HUD overlays, mouse-wheel port cycling, and catenary wire rendering.
 */
public final class BrasswireClient {
    private BrasswireClient() {}

    @EventBusSubscriber(modid = CreateBrasswire.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent
        public static void onConstructMod(FMLConstructModEvent event) {
            BrasswirePartialModels.init();
        }

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                net.createmod.ponder.foundation.PonderIndex.addPlugin(
                        new com.exotria.createbrasswire.client.ponder.BrasswirePonderPlugin());
                SimpleBlockEntityVisualizer.builder(ModBlockEntities.WIRE_GATE.get())
                        .factory(PidNeedleVisual::new)
                        .skipVanillaRender(be -> true)
                        .apply();
                SimpleBlockEntityVisualizer.builder(ModBlockEntities.WIRED_SPEED_REGULATOR.get())
                        .factory(com.simibubi.create.content.kinetics.transmission.SplitShaftVisual::new)
                        .skipVanillaRender(be -> true)
                        .apply();
                SimpleBlockEntityVisualizer.builder(ModBlockEntities.WIRED_STEPPER.get())
                        .factory(com.simibubi.create.content.kinetics.transmission.SplitShaftVisual::new)
                        .skipVanillaRender(be -> true)
                        .apply();
                SimpleBlockEntityVisualizer.builder(ModBlockEntities.PRECISION_SERVO.get())
                        .factory(com.simibubi.create.content.kinetics.transmission.SplitShaftVisual::new)
                        .skipVanillaRender(be -> true)
                        .apply();
                SimpleBlockEntityVisualizer.builder(ModBlockEntities.WIRED_LINEAR_CONTROLLER.get())
                        .factory(com.simibubi.create.content.kinetics.transmission.SplitShaftVisual::new)
                        .skipVanillaRender(be -> true)
                        .apply();
                SimpleBlockEntityVisualizer.builder(ModBlockEntities.HARMONIC_DYNAMO.get())
                        .factory(com.exotria.createbrasswire.client.render.HarmonicDynamoVisual::new)
                        .skipVanillaRender(be -> true)
                        .apply();
                SimpleBlockEntityVisualizer.builder(ModBlockEntities.RESONANT_MILL.get())
                        .factory(com.simibubi.create.content.kinetics.base.SingleAxisRotatingVisual.of(
                                com.exotria.createbrasswire.client.render.BrasswirePartialModels.RESONANT_MILL_COG))
                        .skipVanillaRender(be -> true)
                        .apply();
                SimpleBlockEntityVisualizer.builder(ModBlockEntities.BRASS_PUNCHCARD_CAROUSEL.get())
                        .factory(com.exotria.createbrasswire.client.render.PunchcardCarouselVisual::new)
                        .skipVanillaRender(be -> true)
                        .apply();
                SimpleBlockEntityVisualizer.builder(ModBlockEntities.BRASS_FLYWHEEL_GYRO.get())
                        .factory(com.simibubi.create.content.kinetics.base.OrientedRotatingVisual.backHorizontal(
                                com.simibubi.create.AllPartialModels.SHAFT_HALF))
                        .skipVanillaRender(be -> true)
                        .apply();
            });
        }

        @SubscribeEvent
        public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
            event.registerAbove(
                    VanillaGuiLayers.CROSSHAIR,
                    ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "hud_overlay"),
                    BrasswireHudOverlay::render
            );
            event.registerAbove(
                    VanillaGuiLayers.HOTBAR,
                    ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "aviator_monocle_hud"),
                    com.exotria.createbrasswire.client.hud.WireHudOverlay::render
            );
            event.registerAbove(
                    VanillaGuiLayers.HOTBAR,
                    ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "periscope_viewport"),
                    com.exotria.createbrasswire.client.camera.ClientPeriscopeController::renderPeriscopeOverlay
            );
        }

        @SubscribeEvent
        public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(ModBlockEntities.WIRE_SCREEN.get(), WireScreenRenderer::new);
            event.registerBlockEntityRenderer(ModBlockEntities.WIRE_GATE.get(), WireGateNeedleRenderer::new);
            event.registerBlockEntityRenderer(ModBlockEntities.HOLO_PROJECTOR.get(),
                    com.exotria.createbrasswire.client.render.HoloProjectorRenderer::new);
            event.registerBlockEntityRenderer(ModBlockEntities.WIRED_ARTICULATED_ARM.get(),
                    com.exotria.createbrasswire.client.render.WiredArmRenderer::new);
            event.registerBlockEntityRenderer(
                    ModBlockEntities.WIRED_SPEED_REGULATOR.get(),
                    com.simibubi.create.content.kinetics.transmission.SplitShaftRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.WIRED_STEPPER.get(),
                    com.simibubi.create.content.kinetics.transmission.SplitShaftRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.PRECISION_SERVO.get(),
                    com.simibubi.create.content.kinetics.transmission.SplitShaftRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.WIRED_LINEAR_CONTROLLER.get(),
                    com.simibubi.create.content.kinetics.transmission.SplitShaftRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.HARMONIC_DYNAMO.get(),
                    com.exotria.createbrasswire.client.render.HarmonicDynamoRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.RESONANT_MILL.get(),
                    com.exotria.createbrasswire.client.render.ResonantMillRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.BRASS_PUNCHCARD_CAROUSEL.get(),
                    com.exotria.createbrasswire.client.render.PunchcardCarouselRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.BRASS_PHONOGRAPH.get(),
                    com.exotria.createbrasswire.client.render.BrassPhonographRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.BRASS_RANGER.get(),
                    com.exotria.createbrasswire.client.render.BrassRangerRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.BRASS_GIMBAL_AIMER.get(),
                    com.exotria.createbrasswire.client.render.BrassGimbalAimerRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.WIRED_BRASS_WINCH.get(),
                    com.exotria.createbrasswire.client.render.WiredBrassWinchRenderer::new
            );
            event.registerBlockEntityRenderer(
                    ModBlockEntities.BRASS_FLYWHEEL_GYRO.get(),
                    com.simibubi.create.content.kinetics.base.ShaftRenderer::new
            );
            event.registerBlockEntityRenderer(
                    com.exotria.createbrasswire.registry.ModBlockEntities.WIRE_TOUCHSCREEN.get(),
                    com.exotria.createbrasswire.client.render.WireTouchscreenRenderer::new
            );
            event.registerEntityRenderer(
                    com.exotria.createbrasswire.registry.ModEntities.BRASSWIRE_SEAT.get(),
                    net.minecraft.client.renderer.entity.NoopRenderer::new
            );
            event.registerEntityRenderer(
                    com.exotria.createbrasswire.registry.ModEntities.CLOCKWORK_DRONE.get(),
                    com.exotria.createbrasswire.client.render.ClockworkDroneRenderer::new
            );
        }

        @SubscribeEvent
        public static void onRegisterBlockColors(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Block event) {
            event.register(
                    (state, level, pos, tintIndex) -> {
                        if (level != null && pos != null && tintIndex >= 0
                                && level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.base.AbstractWireBlockEntity wireBe) {
                            return 0xFF000000 | wireBe.getSlotVisual(tintIndex).tintRgb();
                        }
                        return 0xFFFFFFFF;
                    },
                    com.exotria.createbrasswire.registry.ModBlocks.WIRE_GATE.get(),
                    com.exotria.createbrasswire.registry.ModBlocks.WIRE_INDICATOR.get(),
                    com.exotria.createbrasswire.registry.ModBlocks.WIRE_BUTTON.get(),
                    com.exotria.createbrasswire.registry.ModBlocks.WIRE_RGB_LAMP.get(),
                    com.exotria.createbrasswire.registry.ModBlocks.FX_EMITTER.get(),
                    com.exotria.createbrasswire.registry.ModBlocks.COCKPIT_BUTTON.get(),
                    com.exotria.createbrasswire.registry.ModBlocks.WIRE_TOUCHSCREEN.get()
            );
            event.register(
                    (state, level, pos, tintIndex) -> {
                        if (level != null && pos != null
                                && level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.physics.PhaseBlockEntity phase) {
                            if (phase.hasMimicState() && (!state.hasProperty(com.exotria.createbrasswire.content.physics.PhaseBlock.SOLID)
                                    || state.getValue(com.exotria.createbrasswire.content.physics.PhaseBlock.SOLID))) {
                                return net.minecraft.client.Minecraft.getInstance().getBlockColors()
                                        .getColor(phase.getMimicState(), level, pos, tintIndex);
                            }
                            if (tintIndex == 0) {
                                return 0xFF000000 | phase.getTintRgb();
                            }
                        }
                        return tintIndex == 0
                                ? (0xFF000000 | com.exotria.createbrasswire.core.physics.PhaseBlockLogic.DEFAULT_COLOR_RGB)
                                : 0xFFFFFFFF;
                    },
                    com.exotria.createbrasswire.registry.ModBlocks.PHASE_BLOCK.get()
            );
        }

        @SubscribeEvent
        public static void onRegisterItemColors(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Item event) {
            event.register(
                    (stack, tintIndex) -> tintIndex == 0
                            ? (0xFF000000 | com.exotria.createbrasswire.content.io.WireRgbLampBlockEntity.DEFAULT_LAMP_RGB)
                            : 0xFFFFFFFF,
                    com.exotria.createbrasswire.registry.ModItems.WIRE_RGB_LAMP.get()
            );
            event.register(
                    (stack, tintIndex) -> tintIndex == 0 ? 0xFFE11D48 : 0xFFFFFFFF,
                    com.exotria.createbrasswire.registry.ModItems.COCKPIT_BUTTON.get()
            );
            event.register(
                    (stack, tintIndex) -> tintIndex == 1
                            ? (0xFF000000 | com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem.getStripeColorRgb(stack))
                            : 0xFFFFFFFF,
                    com.exotria.createbrasswire.registry.ModItems.BRASS_PUNCHCARD.get(),
                    com.exotria.createbrasswire.registry.ModItems.HIGH_DENSITY_PUNCHCARD.get()
            );
        }

        @SubscribeEvent
        public static void onRegisterClientExtensions(
                net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event
        ) {
            event.registerItem(new net.neoforged.neoforge.client.extensions.common.IClientItemExtensions() {
                @Override
                public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                    return com.exotria.createbrasswire.client.render.ToolgunItemRenderer.getInstance();
                }

                @Override
                public boolean applyForgeHandTransform(
                        com.mojang.blaze3d.vertex.PoseStack poseStack,
                        net.minecraft.client.player.LocalPlayer player,
                        net.minecraft.world.entity.HumanoidArm arm,
                        net.minecraft.world.item.ItemStack itemInHand,
                        float partialTick,
                        float equipProcess,
                        float swingProcess
                ) {
                    com.exotria.createbrasswire.client.render.ToolgunItemRenderer.cancelViewBob(poseStack, player, partialTick);
                    return false;
                }
            }, com.exotria.createbrasswire.registry.ModItems.WIRING_TOOL.get());

            event.registerFluidType(new net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions() {
                private static final ResourceLocation STILL = ResourceLocation.withDefaultNamespace("block/water_still");
                private static final ResourceLocation FLOW = ResourceLocation.withDefaultNamespace("block/water_flow");

                @Override
                public ResourceLocation getStillTexture() {
                    return STILL;
                }

                @Override
                public ResourceLocation getFlowingTexture() {
                    return FLOW;
                }

                @Override
                public int getTintColor() {
                    return 0xE678D86E; // Pale mint slime-green mucilage
                }
            }, com.exotria.createbrasswire.registry.ModFluids.LIQUID_SLIME_TYPE.get());
        }

        @SubscribeEvent
        public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
            Map<ModelResourceLocation, BakedModel> models = event.getModels();
            for (Map.Entry<ModelResourceLocation, BakedModel> entry : models.entrySet()) {
                ModelResourceLocation loc = entry.getKey();
                if (!CreateBrasswire.MOD_ID.equals(loc.id().getNamespace())) {
                    continue;
                }
                // Wrap the 3D Brass Toolgun item model so ToolgunItemRenderer draws live CRT content onto top_crt_screen
                if ("wiring_tool".equals(loc.id().getPath())
                        && ModelResourceLocation.INVENTORY_VARIANT.equals(loc.variant())) {
                    BakedModel original = entry.getValue();
                    com.exotria.createbrasswire.client.render.ToolgunItemRenderer.setBaseModel(original);
                    entry.setValue(new com.exotria.createbrasswire.client.render.ToolgunItemRenderer.CustomBakedModel(original));
                    continue;
                }
                // Full-face panels & full blocks keep their baked models directly
                String path = loc.id().getPath();
                if ("wire_screen".equals(path)
                        || "wire_touchscreen".equals(path)
                        || "wire_rgb_lamp".equals(path)
                        || "brass_throttle_lever".equals(path)
                        || "brass_panel_slider".equals(path)
                        || "cockpit_button".equals(path)
                        || "clawfoot_bathtub".equals(path)
                        || "brass_containment_pod".equals(path)
                        || "aviator_captain_chair".equals(path)
                        || "bucket_seat".equals(path)
                        || "wired_speed_regulator".equals(path)
                        || "wired_stepper".equals(path)
                        || "precision_servo".equals(path)
                        || "wired_linear_controller".equals(path)
                        || "harmonic_dynamo".equals(path)
                        || "resonant_crystal_cluster".equals(path)
                        || "resonant_mill".equals(path)
                        || "brass_card_deck".equals(path)
                        || "brass_punchcard_carousel".equals(path)
                        || "brass_phonograph".equals(path)
                        || "brass_pressure_plate".equals(path)
                        || "brass_tripwire_hook".equals(path)
                        || "spun_brass_wire".equals(path)
                        || "wired_brass_rail".equals(path)
                        || "brass_ranger".equals(path)
                        || "brass_gimbal_aimer".equals(path)
                        || "wire_sculk_sensor".equals(path)
                        || "electromagnetic_docking_coupler".equals(path)
                        || "wired_brass_winch".equals(path)
                        || "brass_linear_thruster".equals(path)
                        || "brass_vector_thruster".equals(path)
                        || "brass_flywheel_gyro".equals(path)
                        || "liquid_slime".equals(path)
                        || "wired_shipyard_nozzle".equals(path)
                        || "creative_linear_thruster".equals(path)
                        || "creative_vector_thruster".equals(path)
                        || "creative_hoverball".equals(path)
                        || "wire_portal".equals(path)
                        || "wire_chunkloader".equals(path)
                        || "optical_brass_conduit".equals(path)
                        || "resonant_calibrator".equals(path)
                        || "wire_speaker".equals(path)
                        || "interdimensional_radio_relay".equals(path)
                        || "multiplexed_radio_mast".equals(path)
                        || "personal_transceiver".equals(path)
                        || "hud_transmitter".equals(path)
                        || "wire_camera".equals(path)
                        || "holo_projector".equals(path)
                        || "precision_etcher".equals(path)
                        || "lightning_harvester".equals(path)
                        || "wired_articulated_arm".equals(path)
                        || "resonant_dish".equals(path)
                        || "seismic_thumper".equals(path)
                        || "makers_cache".equals(path)
                        || "harmonic_vault".equals(path)
                        || "sculk_stasis_jar".equals(path)
                        || "warden_heart_jar".equals(path)
                        || "automaton_head".equals(path)
                        || "replica_automaton_head".equals(path)
                        || "phase_stabilizer".equals(path)
                        || "brass_launch_mortar".equals(path)
                        || "brass_recall_pod".equals(path)
                        || "brass_drone_dock".equals(path)
                        || "computer_interface".equals(path)) {
                    continue;
                }
                if ("phase_block".equals(path)) {
                    if (!ModelResourceLocation.INVENTORY_VARIANT.equals(loc.variant())
                            && !ModelResourceLocation.STANDALONE_VARIANT.equals(loc.variant())) {
                        entry.setValue(new com.exotria.createbrasswire.client.render.PhaseBlockBakedModel(entry.getValue()));
                    }
                    continue;
                }
                // Wrap all 3x3 micro-chip world blockstate variants (not item "inventory" models) in ChipGridBakedModel
                if (!ModelResourceLocation.INVENTORY_VARIANT.equals(loc.variant())
                        && !ModelResourceLocation.STANDALONE_VARIANT.equals(loc.variant())) {
                    entry.setValue(new ChipGridBakedModel(entry.getValue(), event.getTextureGetter()));
                }
            }
        }
    }

    @EventBusSubscriber(modid = CreateBrasswire.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
                WireScreenRenderer.resetFrameBudget();
            }
            WireLevelRenderer.onRenderLevelStage(event);
            com.exotria.createbrasswire.client.render.ChipLabelRenderer.onRenderLevelStage(event);
            com.exotria.createbrasswire.client.render.MiniReadoutRenderer.onRenderLevelStage(event);
            com.exotria.createbrasswire.client.render.SplineRibbonRenderer.onRenderLevelStage(event);
            com.exotria.createbrasswire.client.render.ClientFxRenderer.onRenderLevelStage(event);
        }

        @SubscribeEvent
        public static void onClientTickPre(ClientTickEvent.Pre event) {
            ClientPodInputHandler.onClientTickPre();
        }

        @SubscribeEvent
        public static void onClientTickPost(ClientTickEvent.Post event) {
            BrasswireHudOverlay.onClientTick();
            ClientAnalogDragController.onClientTick();
            ClientToolgunInput.onClientTick();
            com.exotria.createbrasswire.client.render.ClientFxParticleEngine.onClientTick();
            com.exotria.createbrasswire.client.camera.ClientPeriscopeController.onClientTick();
        }

        @SubscribeEvent
        public static void onComputeCameraAngles(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles event) {
            com.exotria.createbrasswire.client.camera.ClientPeriscopeController.onComputeCameraAngles(event);
        }

        @SubscribeEvent
        public static void onComputeFov(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFov event) {
            com.exotria.createbrasswire.client.camera.ClientPeriscopeController.onComputeFov(event);
        }

        @SubscribeEvent
        public static void onKeyInput(InputEvent.Key event) {
            ClientPodInputHandler.onKeyInput(event);
        }

        @SubscribeEvent
        public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
            ClientAnalogDragController.onInteractionKey(event);
            if (!event.isCanceled()) {
                ClientToolgunInput.onInteractionKey(event);
            }
        }

        @SubscribeEvent
        public static void onCalculatePlayerTurn(net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent event) {
            ClientAnalogDragController.onCalculatePlayerTurn(event);
        }

        @SubscribeEvent
        public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
            if (ClientAnalogDragController.isDragging()) {
                event.setCanceled(true);
                return;
            }
            if (ClientPodInputHandler.onMouseScroll(event)) {
                return;
            }
            BrasswireHudOverlay.onMouseScroll(event);
        }

        @SubscribeEvent
        public static void onMovementInputUpdate(net.neoforged.neoforge.client.event.MovementInputUpdateEvent event) {
            ClientPodInputHandler.onMovementInputUpdate(event);
        }

        @SubscribeEvent
        public static void onClientLogout(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
            ClientPodInputHandler.reset();
            com.exotria.createbrasswire.client.hud.ClientWireHudState.reset();
            com.exotria.createbrasswire.client.camera.ClientPeriscopeController.exitLocal(false);
        }

        @SubscribeEvent
        public static void onLevelUnload(LevelEvent.Unload event) {
            if (event.getLevel() instanceof net.minecraft.world.level.Level lvl && lvl.isClientSide) {
                ClientWireRegistry.clear(lvl);
                com.exotria.createbrasswire.client.render.ClientFxParticleEngine.clear();
                com.exotria.createbrasswire.client.render.ClientFxRenderer.clear();
                LiveInspectState.clear();
                ClientTraceState.clearAll();
                ClientAnalogDragController.cancel();
                ClientToolgunInput.cancelGesture();
                ClientPodInputHandler.reset();
                com.exotria.createbrasswire.client.hud.ClientWireHudState.reset();
                com.exotria.createbrasswire.client.camera.ClientPeriscopeController.exitLocal(false);
            }
        }
    }
}
