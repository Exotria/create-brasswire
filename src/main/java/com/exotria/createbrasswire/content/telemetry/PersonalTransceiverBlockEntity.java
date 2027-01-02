package com.exotria.createbrasswire.content.telemetry;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic;
import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic.BlackBoxBuffer;
import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic.BlackBoxSample;
import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic.PlayerSnapshot;
import com.exotria.createbrasswire.core.telemetry.PlayerTelemetryLogic.WatchdogResult;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Priority 5A {@code Personal Transceiver} block entity ({@code personal_transceiver}).
 *
 * <p>Performs O(1) UUID lookups at {@code 4 Hz} (0 work when unbound), enforces the player's
 * opt-in {@link BrassTransponderItem} privacy kill-switch, runs inventory/potion/vital watchdogs,
 * logs a 60-second ring buffer to {@code BlackBoxLog}, and delivers rate-limited {@code Chime} /
 * {@code Toast} wireless downlinks directly to the bound player.
 */
public class PersonalTransceiverBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Chime", 0.0),
            PortSpec.stringInput("Toast"),
            PortSpec.numberInput("ToastTrigger", 0.0).asAdvanced(),
            PortSpec.stringInput("WatchItem").asAdvanced(),
            PortSpec.stringInput("WatchEffect").asAdvanced(),
            PortSpec.numberInput("LowHealthThresh", PlayerTelemetryLogic.DEFAULT_LOW_HEALTH_THRESHOLD).asAdvanced(),
            PortSpec.numberInput("Aux1", 0.0).asAdvanced(),
            PortSpec.numberInput("Aux2", 0.0).asAdvanced(),

            PortSpec.numberOutput("Linked"),
            PortSpec.stringOutput("PlayerName"),
            PortSpec.vectorOutput("Pos"),
            PortSpec.numberOutput("Health"),
            PortSpec.numberOutput("Food"),
            PortSpec.stringOutput("Dimension"),
            PortSpec.vectorOutput("LookDir").asAdvanced(),
            PortSpec.numberOutput("Air").asAdvanced(),
            PortSpec.stringOutput("Biome").asAdvanced(),
            PortSpec.numberOutput("LowHealthAlert").asAdvanced(),
            PortSpec.numberOutput("WatchItemCount").asAdvanced(),
            PortSpec.numberOutput("WatchEffectActive").asAdvanced(),
            PortSpec.logBufferOutput("BlackBoxLog").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    @Nullable
    private UUID boundPlayerUuid = null;
    private String boundPlayerName = "";

    private final BlackBoxBuffer blackBox = new BlackBoxBuffer();
    private boolean linked = false;
    private String lastWatchdogStatus = "UNBOUND";

    // Cached input state for downlink edge triggers & watchdogs
    private boolean prevChimeHigh = false;
    private long lastChimeTick = -100L;
    private String prevToastText = "";
    private boolean prevToastTrig = false;
    private long lastToastTick = -100L;
    private String watchItemId = "";
    private String watchEffectId = "";
    private double lowHealthThresh = PlayerTelemetryLogic.DEFAULT_LOW_HEALTH_THRESHOLD;
    private boolean chunkUnloaded = false;

    public PersonalTransceiverBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PERSONAL_TRANSCEIVER.get(), pos, state);
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public void bindPlayer(Player player) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        boundPlayerUuid = player.getUUID();
        boundPlayerName = player.getGameProfile().getName();
        blackBox.clear();
        setChanged();
        syncClient();
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        sl.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.55f, 1.35f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.transceiver_bound", boundPlayerName), true);
    }

    public void unbindPlayer(Player player) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        boundPlayerUuid = null;
        boundPlayerName = "";
        linked = false;
        lastWatchdogStatus = "UNBOUND";
        blackBox.clear();
        setChanged();
        syncClient();
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        sl.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.45f, 0.8f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.transceiver_unbound"), true);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || boundPlayerUuid == null) {
            return;
        }
        if ((sl.getGameTime() + worldPosition.hashCode()) % PlayerTelemetryLogic.POLL_INTERVAL_TICKS != 0) {
            return;
        }
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level == null) return;
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
        } else if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().unloadNode(nodeAddr());
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl && !chunkUnloaded) {
                LevelWireGraphHost.get(sl).engine().unregisterNode(nodeAddr());
            }
        }
        super.setRemoved();
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) return;
        boolean changed = OffsetTransformUtil.transformConnectionMap(
                inputConnections,
                offset -> PosUtil.toGrid(transform.applyWithoutOffset(PosUtil.toBlock(offset))),
                vec -> {
                    Vec3 r = transform.applyWithoutOffsetUncentered(new Vec3(vec.x(), vec.y(), vec.z()));
                    return new Vec3d(r.x, r.y, r.z);
                }
        );
        if (changed) { setChanged(); syncClient(); }
    }

    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public WireValue getOutputValue(String id) {
        WireValue v = outputs.get(id);
        if (v != null) return v;
        PortSpec spec = findPort(id, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }
    @Override public Map<String, WireConnection> getInputConnections() { return Collections.unmodifiableMap(inputConnections); }
    @Override public WireValue getCachedInputValue(String id) { return cachedInputs.get(id); }
    @Override public void setCachedInputValue(String id, WireValue v) { if (v == null) cachedInputs.remove(id); else cachedInputs.put(id, v); }
    @Override public WireValue getConstantOverride(String id) { return constantOverrides.get(id); }
    @Override public void setConnection(int slot, String id, WireConnection c) {
        if (c == null) { inputConnections.remove(id); cachedInputs.remove(id); } else { inputConnections.put(id, c); }
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
        setChanged(); syncClient();
    }
    @Override public boolean removeConnection(int slot, String id) {
        if (inputConnections.remove(id) != null) {
            cachedInputs.remove(id);
            setChanged(); syncClient();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
            return true;
        }
        return false;
    }
    @Override public void removeConnectionInternal(int slot, String id) {
        if (inputConnections.remove(id) != null) { cachedInputs.remove(id); setChanged(); syncClient(); }
    }

    @Override
    public boolean evaluate(WireEvaluationContext ctx) {
        if (!(level instanceof ServerLevel sl)) {
            return false;
        }
        long now = sl.getGameTime();
        watchItemId = PlayerTelemetryLogic.normalizeResourceId(ctx.getInput("WatchItem").asString());
        watchEffectId = PlayerTelemetryLogic.normalizeResourceId(ctx.getInput("WatchEffect").asString());
        lowHealthThresh = ctx.getInput("LowHealthThresh").asNumber();

        boolean chimeHigh = ctx.getInput("Chime").asBoolean();
        String toastText = ctx.getInput("Toast").asString().trim();
        boolean toastTrig = ctx.getInput("ToastTrigger").asBoolean();

        ServerPlayer target = boundPlayerUuid != null
                ? sl.getServer().getPlayerList().getPlayer(boundPlayerUuid)
                : null;
        boolean transponderActive = target != null && BrassTransponderItem.hasActiveTransponder(target);

        PlayerSnapshot snap;
        if (target != null && transponderActive) {
            boundPlayerName = target.getGameProfile().getName();
            Vec3 look = target.getLookAngle();
            String dim = target.serverLevel().dimension().location().toString();
            String biome = target.serverLevel().getBiome(target.blockPosition())
                    .unwrapKey().map(k -> k.location().toString()).orElse("minecraft:plains");
            double maxAir = Math.max(1.0, target.getMaxAirSupply());
            double airRatio = Math.max(0.0, Math.min(1.0, target.getAirSupply() / maxAir));
            int itemCount = countWatchedItems(target, watchItemId);
            boolean hasEffect = hasWatchedEffect(target, watchEffectId);

            snap = new PlayerSnapshot(
                    true, true, boundPlayerName,
                    new Vec3d(target.getX(), target.getY(), target.getZ()),
                    new Vec3d(look.x, look.y, look.z),
                    dim, biome,
                    target.getHealth(), target.getMaxHealth(),
                    target.getFoodData().getFoodLevel(),
                    airRatio, itemCount, hasEffect, now
            );

            // Rate-limited Wireless Gear Downlink (Chime + Toast)
            if (PlayerTelemetryLogic.shouldFireChime(prevChimeHigh, chimeHigh, now, lastChimeTick)) {
                lastChimeTick = now;
                target.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.7f, 1.25f);
            }
            if (PlayerTelemetryLogic.shouldFireToast(prevToastText, toastText, prevToastTrig, toastTrig, now, lastToastTick)) {
                lastToastTick = now;
                target.displayClientMessage(Component.literal("[Transponder] " + toastText).withStyle(ChatFormatting.GOLD), true);
            }
        } else {
            snap = PlayerSnapshot.OFFLINE;
        }
        prevChimeHigh = chimeHigh;
        prevToastText = toastText;
        prevToastTrig = toastTrig;

        WatchdogResult wd = PlayerTelemetryLogic.evaluateWatchdogs(snap, lowHealthThresh);
        boolean wasLinked = linked;
        linked = wd.linked();
        lastWatchdogStatus = boundPlayerUuid == null ? "UNBOUND" : wd.statusSummary();

        if (linked) {
            blackBox.record(new BlackBoxSample(now, snap.pos(), snap.health(), snap.dimension(), wd.statusSummary()));
        }

        if (wasLinked != linked) {
            BlockState state = getBlockState();
            if (state.hasProperty(PersonalTransceiverBlock.LINKED)
                    && state.getValue(PersonalTransceiverBlock.LINKED) != linked) {
                sl.setBlock(worldPosition, state.setValue(PersonalTransceiverBlock.LINKED, linked), Block.UPDATE_CLIENTS);
            }
            syncClient();
        }

        boolean changed = false;
        changed |= putOut("Linked", WireValue.ofBoolean(linked));
        changed |= putOut("PlayerName", WireValue.ofString(snap.isLinked() ? snap.name() : ""));
        changed |= putOut("Pos", WireValue.ofVector(snap.isLinked() ? snap.pos() : Vec3d.ZERO));
        changed |= putOut("Health", WireValue.ofNumber(snap.isLinked() ? snap.health() : 0.0));
        changed |= putOut("Food", WireValue.ofNumber(snap.isLinked() ? snap.food() : 0.0));
        changed |= putOut("Dimension", WireValue.ofString(snap.isLinked() ? snap.dimension() : ""));
        changed |= putOut("LookDir", WireValue.ofVector(snap.isLinked() ? snap.lookDir() : Vec3d.ZERO));
        changed |= putOut("Air", WireValue.ofNumber(snap.isLinked() ? snap.airRatio() : 0.0));
        changed |= putOut("Biome", WireValue.ofString(snap.isLinked() ? snap.biome() : ""));
        changed |= putOut("LowHealthAlert", WireValue.ofBoolean(wd.lowHealth()));
        changed |= putOut("WatchItemCount", WireValue.ofNumber(wd.watchedItemCount()));
        changed |= putOut("WatchEffectActive", WireValue.ofBoolean(wd.watchedEffectActive()));
        changed |= putOut("BlackBoxLog", WireValue.ofLogBuffer(blackBox.toLogBuffer(12)));
        return changed;
    }

    private static int countWatchedItems(ServerPlayer player, String normalizedItemId) {
        if (normalizedItemId.isEmpty()) {
            return 0;
        }
        ResourceLocation targetLoc = ResourceLocation.tryParse(normalizedItemId);
        if (targetLoc == null) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (!st.isEmpty() && targetLoc.equals(BuiltInRegistries.ITEM.getKey(st.getItem()))) {
                total += st.getCount();
            }
        }
        return total;
    }

    private static boolean hasWatchedEffect(ServerPlayer player, String normalizedEffectId) {
        if (normalizedEffectId.isEmpty()) {
            return false;
        }
        ResourceLocation targetLoc = ResourceLocation.tryParse(normalizedEffectId);
        if (targetLoc == null) {
            return false;
        }
        for (MobEffectInstance inst : player.getActiveEffects()) {
            ResourceLocation id = BuiltInRegistries.MOB_EFFECT.getKey(inst.getEffect().value());
            if (targetLoc.equals(id)) {
                return true;
            }
        }
        return false;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Personal Transceiver"; }
    @Override public String getExtraStatusBadge(int slot) {
        if (boundPlayerUuid == null) return "[UNBOUND]";
        return linked ? "[" + boundPlayerName + "]" : "[NO LINK]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Personal Transceiver").withStyle(ChatFormatting.GOLD));
        if (boundPlayerUuid == null) {
            tooltip.add(Component.literal("    Right-click with a Brass Transponder to bind")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.literal("    Bound: " + boundPlayerName + " · " + (linked ? "LINKED" : "NO LINK / MUTED"))
                    .withStyle(linked ? ChatFormatting.AQUA : ChatFormatting.RED));
            tooltip.add(Component.literal("    Watchdog: " + lastWatchdogStatus)
                    .withStyle(ChatFormatting.YELLOW));
        }
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        if (boundPlayerUuid != null) tag.putUUID("BoundPlayer", boundPlayerUuid);
        if (!boundPlayerName.isEmpty()) tag.putString("BoundName", boundPlayerName);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        boundPlayerUuid = tag.hasUUID("BoundPlayer") ? tag.getUUID("BoundPlayer") : null;
        boundPlayerName = tag.getString("BoundName");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        if (boundPlayerUuid != null) tag.putUUID("BoundPlayer", boundPlayerUuid);
        if (!boundPlayerName.isEmpty()) tag.putString("BoundName", boundPlayerName);
        tag.putBoolean("Linked", linked);
        tag.putString("Watchdog", lastWatchdogStatus);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        boundPlayerUuid = tag.hasUUID("BoundPlayer") ? tag.getUUID("BoundPlayer") : null;
        boundPlayerName = tag.getString("BoundName");
        linked = tag.getBoolean("Linked");
        lastWatchdogStatus = tag.getString("Watchdog");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}
