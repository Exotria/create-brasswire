package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.client.hud.BrasswireHudOverlay;
import com.exotria.createbrasswire.client.hud.LiveInspectState;
import com.exotria.createbrasswire.client.render.ClientWireRegistry;
import com.exotria.createbrasswire.client.render.WireLevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Client-side event registration for HUD overlays, mouse-wheel port cycling, and catenary wire rendering.
 */
public final class BrasswireClient {
    private BrasswireClient() {}

    @EventBusSubscriber(modid = CreateBrasswire.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent
        public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
            event.registerAbove(
                    VanillaGuiLayers.CROSSHAIR,
                    ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "hud_overlay"),
                    BrasswireHudOverlay::render
            );
        }
    }

    @EventBusSubscriber(modid = CreateBrasswire.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            WireLevelRenderer.onRenderLevelStage(event);
        }

        @SubscribeEvent
        public static void onClientTickPost(ClientTickEvent.Post event) {
            BrasswireHudOverlay.onClientTick();
        }

        @SubscribeEvent
        public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
            BrasswireHudOverlay.onMouseScroll(event);
        }

        @SubscribeEvent
        public static void onLevelUnload(LevelEvent.Unload event) {
            if (event.getLevel() instanceof net.minecraft.world.level.Level lvl && lvl.isClientSide) {
                ClientWireRegistry.clear(lvl);
                LiveInspectState.clear();
            }
        }
    }
}
