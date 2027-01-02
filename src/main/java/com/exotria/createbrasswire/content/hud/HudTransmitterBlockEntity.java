package com.exotria.createbrasswire.content.hud;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.hud.WireHudLogic;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import com.exotria.createbrasswire.network.WireHudSyncPayload;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Priority 5A {@code HUD Telemetry Transmitter} block entity ({@code hud_transmitter}).
 *
 * <p>Pushes compact {@link WireHudSyncPayload} updates at {@code 2 Hz} (plus immediate pushes on
 * input change) exclusively to nearby {@link ServerPlayer}s actively wearing or holding a paired
 * {@link AviatorMonocleItem} within {@code Range} (default {@code 128}m). Zero network traffic
 * when no monocle viewers are present.
 */
public class HudTransmitterBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final int HEARTBEAT_TICKS = 10; // 2 Hz keep-alive -> GREEN (< 40t)

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.stringInput("Title"),
            PortSpec.stringInput("Line1"),
            PortSpec.stringInput("Line2"),
            PortSpec.numberInput("BarValue", -1.0),
            PortSpec.stringInput("Key"),
            PortSpec.stringInput("Line3").asAdvanced(),
            PortSpec.stringInput("BarLabel").asAdvanced(),
            PortSpec.numberInput("Color", 0.0).asAdvanced(),
            PortSpec.vectorInput("ArPos").asAdvanced(),
            PortSpec.stringInput("ArLabel").asAdvanced(),
            PortSpec.numberInput("Range", WireHudLogic.DEFAULT_RANGE).asAdvanced(),
            PortSpec.numberInput("Enable", 1.0).asAdvanced(),

            PortSpec.numberOutput("Viewers"),
            PortSpec.numberOutput("Active")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private String storedKey = "hud";
    private String effectiveKey = "hud";
    private String title = "BRASSWIRE HUD";
    private String line1 = "";
    private String line2 = "";
    private String line3 = "";
    private double barValue = -1.0;
    private String barLabel = "";
    private int accentRgb = WireHudLogic.DEFAULT_ACCENT_RGB;
    private boolean hasArMarker = false;
    private Vec3d arPos = Vec3d.ZERO;
    private String arLabel = "";
    private double range = WireHudLogic.DEFAULT_RANGE;
    private boolean enabled = true;
    private int viewerCount = 0;
    private boolean chunkUnloaded = false;

    public HudTransmitterBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HUD_TRANSMITTER.get(), pos, state);
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public void pairMonocle(Player player, ItemStack monocle) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        String key = effectiveKey.isEmpty() ? storedKey : effectiveKey;
        if (key.isEmpty()) {
            key = "hud";
        }
        AviatorMonocleItem.setHudKey(monocle, key);
        sl.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.5f, 1.4f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.monocle_paired", key), true);
        broadcastToViewers(sl);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || !enabled) {
            return;
        }
        if ((sl.getGameTime() + worldPosition.hashCode()) % HEARTBEAT_TICKS != 0) {
            return;
        }
        int prevViewers = viewerCount;
        broadcastToViewers(sl);
        if (prevViewers != viewerCount) {
            outputs.put("Viewers", WireValue.ofNumber(viewerCount));
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
        }
    }

    private void broadcastToViewers(ServerLevel sl) {
        Vec3 global = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition));
        double maxDistSq = range * range;
        int count = 0;
        WireHudSyncPayload payload = new WireHudSyncPayload(
                enabled,
                effectiveKey,
                title,
                line1,
                line2,
                line3,
                barValue,
                barLabel,
                accentRgb,
                hasArMarker,
                arPos.x(),
                arPos.y(),
                arPos.z(),
                arLabel
        );
        for (ServerPlayer sp : sl.players()) {
            ItemStack monocle = AviatorMonocleItem.findActiveMonocle(sp);
            if (monocle.isEmpty()) {
                continue;
            }
            if (!effectiveKey.equalsIgnoreCase(AviatorMonocleItem.getHudKey(monocle))) {
                continue;
            }
            if (sp.position().distanceToSqr(global) <= maxDistSq) {
                PacketDistributor.sendToPlayer(sp, payload);
                count++;
            }
        }
        viewerCount = count;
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
        String wiredKey = WirelessTransceiverRegistry.sanitizeKey(ctx.getInput("Key").asString());
        effectiveKey = !wiredKey.isEmpty() ? wiredKey : (storedKey.isEmpty() ? "hud" : storedKey);

        String rawTitle = ctx.getInput("Title").asString().trim();
        title = rawTitle.isEmpty() ? "BRASSWIRE HUD" : WireHudLogic.truncateLine(rawTitle, 28);
        line1 = WireHudLogic.truncateLine(ctx.getInput("Line1").asString(), 34);
        line2 = WireHudLogic.truncateLine(ctx.getInput("Line2").asString(), 34);
        line3 = WireHudLogic.truncateLine(ctx.getInput("Line3").asString(), 34);

        boolean barWired = inputConnections.containsKey("BarValue") || constantOverrides.containsKey("BarValue");
        barValue = barWired ? WireHudLogic.clampBarValue(ctx.getInput("BarValue").asNumber()) : -1.0;
        barLabel = WireHudLogic.truncateLine(ctx.getInput("BarLabel").asString(), 18);
        accentRgb = WireHudLogic.sanitizeAccentRgb(ctx.getInput("Color").asNumber());

        hasArMarker = inputConnections.containsKey("ArPos") || constantOverrides.containsKey("ArPos");
        arPos = hasArMarker ? ctx.getInput("ArPos").asVector() : Vec3d.ZERO;
        arLabel = WireHudLogic.truncateLine(ctx.getInput("ArLabel").asString(), 16);

        double rawRange = ctx.getInput("Range").asNumber();
        range = (Double.isFinite(rawRange) && rawRange > 0.0) ? Math.max(8.0, Math.min(256.0, rawRange)) : WireHudLogic.DEFAULT_RANGE;
        boolean nextEnabled = ctx.getInput("Enable").asBoolean();

        if (nextEnabled != enabled) {
            enabled = nextEnabled;
            BlockState st = getBlockState();
            if (st.hasProperty(HudTransmitterBlock.ACTIVE) && st.getValue(HudTransmitterBlock.ACTIVE) != enabled) {
                sl.setBlock(worldPosition, st.setValue(HudTransmitterBlock.ACTIVE, enabled), Block.UPDATE_CLIENTS);
            }
            syncClient();
        }
        broadcastToViewers(sl);

        boolean changed = false;
        changed |= putOut("Viewers", WireValue.ofNumber(viewerCount));
        changed |= putOut("Active", WireValue.ofBoolean(enabled));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "HUD Telemetry Transmitter"; }
    @Override public String getExtraStatusBadge(int slot) {
        return enabled ? "[KEY=" + effectiveKey + " V=" + viewerCount + "]" : "[OFF]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    HUD Telemetry Transmitter").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Key: \"" + effectiveKey + "\" · Viewers: " + viewerCount)
                .withStyle(enabled ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putString("HudKey", storedKey);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("HudKey")) storedKey = WirelessTransceiverRegistry.sanitizeKey(tag.getString("HudKey"));
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putString("HudKey", effectiveKey);
        tag.putBoolean("Enabled", enabled);
        tag.putInt("Viewers", viewerCount);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        if (tag.contains("HudKey")) effectiveKey = tag.getString("HudKey");
        enabled = tag.getBoolean("Enabled");
        viewerCount = tag.getInt("Viewers");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}
