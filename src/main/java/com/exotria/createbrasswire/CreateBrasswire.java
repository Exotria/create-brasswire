package com.exotria.createbrasswire;

import com.exotria.createbrasswire.command.BrasswireCommand;
import com.exotria.createbrasswire.compat.WireCompatLoader;
import com.exotria.createbrasswire.compat.create.ModCreateCompat;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.network.InspectSubscriptionManager;
import com.exotria.createbrasswire.network.ModNetworking;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModBlocks;
import com.exotria.createbrasswire.registry.ModCreativeTabs;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

@Mod(CreateBrasswire.MOD_ID)
public class CreateBrasswire {
    public static final String MOD_ID = "create_brasswire";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CreateBrasswire(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.SERVER, BrasswireConfig.SERVER_SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, BrasswireConfig.CLIENT_SPEC);

        ModDataComponents.register(modEventBus);
        com.exotria.createbrasswire.registry.ModAttachments.register(modEventBus);
        com.exotria.createbrasswire.registry.ModFluids.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModItems.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        com.exotria.createbrasswire.registry.ModEntities.register(modEventBus);
        com.exotria.createbrasswire.registry.ModRecipeSerializers.register(modEventBus);
        ModCreativeTabs.register(modEventBus);
        ModCreateCompat.register(modEventBus);
        WireCompatLoader.init(modEventBus);
        com.exotria.createbrasswire.api.StockBackendRegistry.register(
                new com.exotria.createbrasswire.content.logistics.NeoForgeItemHandlerStockBackend());

        modEventBus.addListener(ModNetworking::register);
        modEventBus.addListener(com.exotria.createbrasswire.registry.ModCapabilities::register);
        modEventBus.addListener(com.exotria.createbrasswire.registry.ModDataMaps::register);
        modEventBus.addListener((net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent e) ->
                e.register(com.exotria.createbrasswire.content.physics.WireChunkloaderBlockEntity.TICKET_CONTROLLER));
        modEventBus.addListener(net.neoforged.bus.api.EventPriority.LOW,
                com.exotria.createbrasswire.content.foreign.ForeignBlockAdapters::registerDedicatedAdapters);
        modEventBus.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
                com.exotria.createbrasswire.content.foreign.ForeignBlockAdapters::registerUniversalFallbacks);

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onAddReloadListeners);
        NeoForge.EVENT_BUS.addListener(this::onDatapackSync);
        NeoForge.EVENT_BUS.addListener(this::onLevelLoad);
        NeoForge.EVENT_BUS.addListener(this::onLevelTickPost);
        NeoForge.EVENT_BUS.addListener(this::onServerTickPost);
        NeoForge.EVENT_BUS.addListener(this::onChunkLoad);
        NeoForge.EVENT_BUS.addListener(this::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLogout);
        NeoForge.EVENT_BUS.addListener(this::onBlockBreak);
        NeoForge.EVENT_BUS.addListener(this::onExplosionDetonate);
        NeoForge.EVENT_BUS.addListener(this::onVanillaGameEvent);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(com.exotria.createbrasswire.content.seat.PodSeatManager::onEntityMount);
    }

    private void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            com.exotria.createbrasswire.world.ShowcaseMuseumBuilder.onServerLevelLoad(serverLevel);
        }
    }

    private void onPlayerLoggedIn(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (BrasswireConfig.SERVER_SPEC.isLoaded()) {
            com.exotria.createbrasswire.core.compat.CompatQuarantine.setConfigDisabledModules(
                    BrasswireConfig.SERVER.disabledCompatModules.get());
        }
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) {
            com.exotria.createbrasswire.world.ShowcaseMuseumBuilder.onPlayerJoinShowcase(sp);
            if (com.exotria.createbrasswire.core.compat.CompatQuarantine.shouldNotifyPlayerOnJoin(sp.getUUID())) {
                String notice = com.exotria.createbrasswire.core.compat.CompatQuarantine.formatJoinNotice();
                if (!notice.isBlank()) {
                    sp.sendSystemMessage(net.minecraft.network.chat.Component.literal(notice)
                            .withStyle(net.minecraft.ChatFormatting.YELLOW));
                }
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        BrasswireCommand.register(event.getDispatcher());
    }

    private void onAddReloadListeners(net.neoforged.neoforge.event.AddReloadListenerEvent event) {
        event.addListener(new com.exotria.createbrasswire.content.foreign.AnchorOverrideRegistry());
        event.addListener(new com.exotria.createbrasswire.content.data.AutomatonBountyRegistry());
        event.addListener(new com.exotria.createbrasswire.content.data.FxEmitterPresetRegistry());
    }

    private void onDatapackSync(net.neoforged.neoforge.event.OnDatapackSyncEvent event) {
        var payload = new com.exotria.createbrasswire.network.AnchorOverrideSyncPayload(
                com.exotria.createbrasswire.content.foreign.AnchorOverrideRegistry.getServerSpecs()
        );
        event.getRelevantPlayers().forEach(player ->
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, payload));
    }

    private void onLevelTickPost(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            com.exotria.createbrasswire.world.ShowcaseMuseumBuilder.onServerLevelTick(serverLevel);
            LevelWireGraphHost.get(serverLevel).tickServer();
        }
    }

    private void onServerTickPost(ServerTickEvent.Post event) {
        InspectSubscriptionManager.tickServer(event.getServer());
        com.exotria.createbrasswire.network.TraceSessionManager.tickServer(event.getServer());
        com.exotria.createbrasswire.content.resonance.PhaseShiftHarnessItem.tickActivePlayers(event.getServer());
    }

    private void onChunkLoad(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            LevelWireGraphHost host = LevelWireGraphHost.getIfPresent(serverLevel);
            if (host != null) {
                var cp = event.getChunk().getPos();
                host.onChunkLoaded(cp.x, cp.z);
            }
        }
    }

    private void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            LevelWireGraphHost.clearLevel(serverLevel);
            com.exotria.createbrasswire.content.seat.PodSeatManager.onLevelUnload(serverLevel);
            String dim = serverLevel.dimension().location().toString();
            com.exotria.createbrasswire.core.sensor.ResonanceTagRegistry.clearDimension(dim);
            com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry.clearDimension(dim);
            com.exotria.createbrasswire.core.sensor.BreachDetectorRegistry.clearDimension(dim);
            com.exotria.createbrasswire.core.sensor.SculkAcousticRegistry.clearDimension(dim);
            com.exotria.createbrasswire.core.physics.DockingCouplerRegistry.clearDimension(dim);
            com.exotria.createbrasswire.content.physics.WireChunkloaderBlockEntity.clearDimension(dim);
            com.exotria.createbrasswire.core.bus.LocalGroupBusRegistry.clearDimension(dim);
            com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry.clearDimension(dim);
            com.exotria.createbrasswire.content.resonance.PhaseShiftHarnessItem.clearAll();
        }
    }

    private void onVanillaGameEvent(net.neoforged.neoforge.event.VanillaGameEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel sl)) {
            return;
        }
        String dim = sl.dimension().location().toString();
        if (!com.exotria.createbrasswire.core.sensor.SculkAcousticRegistry.hasListeners(dim)) {
            return;
        }
        String soundName = event.getVanillaEvent().getRegisteredName();
        double freqHz = com.exotria.createbrasswire.core.sensor.SculkAcousticLogic.classifyFrequencyHz(soundName);
        double hbHz = 0.0;
        double agitation = 0.0;
        var cause = event.getCause();
        com.exotria.createbrasswire.core.value.TargetRef src = com.exotria.createbrasswire.core.value.TargetRef.EMPTY;
        if (cause != null) {
            src = com.exotria.createbrasswire.core.value.TargetRef.ofEntity(
                    cause.getUUID(), dim, cause.getName().getString());
            if (cause instanceof net.minecraft.world.entity.monster.warden.Warden warden) {
                agitation = com.exotria.createbrasswire.core.sensor.SculkAcousticLogic
                        .computeWardenAgitation(warden.getClientAngerLevel());
                hbHz = com.exotria.createbrasswire.core.sensor.SculkAcousticLogic
                        .computeWardenHeartbeatHz(agitation);
            }
        }
        var global = com.exotria.createbrasswire.compat.sable.SableHelper.projectToGlobal(sl, event.getEventPosition());
        com.exotria.createbrasswire.core.sensor.SculkAcousticRegistry.emitAcoustic(
                dim, soundName,
                new com.exotria.createbrasswire.core.value.Vec3d(global.x, global.y, global.z),
                freqHz, src, hbHz, agitation,
                (a, b) -> com.exotria.createbrasswire.content.sensor.WireSculkSensorBlockEntity.isWoolOccluded(sl, a, b)
        );
    }

    private void onBlockBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel sl)) {
            return;
        }
        String dim = sl.dimension().location().toString();
        if (!com.exotria.createbrasswire.core.sensor.BreachDetectorRegistry.hasListenersInDimension(dim)) {
            return;
        }
        var global = com.exotria.createbrasswire.compat.sable.SableHelper.projectToGlobal(
                sl, net.minecraft.world.phys.Vec3.atCenterOf(event.getPos()));
        com.exotria.createbrasswire.core.sensor.BreachDetectorRegistry.notifyBreach(
                dim, new com.exotria.createbrasswire.core.value.Vec3d(global.x, global.y, global.z));
    }

    private void onExplosionDetonate(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) {
            return;
        }
        String dim = sl.dimension().location().toString();
        if (!com.exotria.createbrasswire.core.sensor.BreachDetectorRegistry.hasListenersInDimension(dim)) {
            return;
        }
        var affected = event.getAffectedBlocks();
        if (!affected.isEmpty()) {
            // Explosion#toBlow includes air & fluid cells along blast rays; filter strictly to solid destructible
            // blocks and dispatch in one batch so BreachDetector FIFO queues record real hull holes at 1 eval/blast.
            java.util.List<com.exotria.createbrasswire.core.value.Vec3d> breachedCenters = new java.util.ArrayList<>();
            for (net.minecraft.core.BlockPos pos : affected) {
                var st = sl.getBlockState(pos);
                if (!st.isAir() && st.getFluidState().isEmpty() && st.getDestroySpeed(sl, pos) >= 0.0f) {
                    var global = com.exotria.createbrasswire.compat.sable.SableHelper.projectToGlobal(
                            sl, net.minecraft.world.phys.Vec3.atCenterOf(pos));
                    breachedCenters.add(new com.exotria.createbrasswire.core.value.Vec3d(global.x, global.y, global.z));
                }
            }
            if (!breachedCenters.isEmpty()) {
                com.exotria.createbrasswire.core.sensor.BreachDetectorRegistry.notifyBreaches(dim, breachedCenters);
            }
        }
    }

    private void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        InspectSubscriptionManager.onPlayerLoggedOut(event.getEntity().getUUID());
        com.exotria.createbrasswire.network.TraceSessionManager.onPlayerLoggedOut(event.getEntity().getUUID());
        com.exotria.createbrasswire.content.seat.PodSeatManager.onPlayerLogout(event.getEntity().getUUID());
    }
}
