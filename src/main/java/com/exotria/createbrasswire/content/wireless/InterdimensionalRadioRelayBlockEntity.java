package com.exotria.createbrasswire.content.wireless;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry.InterdimReceiveState;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Event-driven {@code Interdimensional Radio Relay} block entity ({@code 0} idle TPS).
 *
 * <p>Bridges 4 typed {@code ANY} channels across dimensions on a keyed link (Overworld, Nether,
 * End, or modded dimensions; Sable sublevels always inherit their host dimension).
 */
public class InterdimensionalRadioRelayBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final int SYNC_CARD_STRIPE_RGB = 0xB86BFF;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("Tx"),
            PortSpec.stringInput("Key"),
            PortSpec.numberInput("Channel", 0.0).asAdvanced(),
            PortSpec.anyInput("Tx_2").asAdvanced(),
            PortSpec.anyInput("Tx_3").asAdvanced(),
            PortSpec.anyInput("Tx_4").asAdvanced(),

            PortSpec.anyOutput("Rx"),
            PortSpec.numberOutput("Linked"),
            PortSpec.numberOutput("SignalStrength"),
            PortSpec.numberOutput("CrossDim"),
            PortSpec.stringOutput("PartnerDim"),
            PortSpec.anyOutput("Rx_2").asAdvanced(),
            PortSpec.anyOutput("Rx_3").asAdvanced(),
            PortSpec.anyOutput("Rx_4").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private String storedKey = "";
    private int storedChannel = 0;

    private String registeredDim = "";
    private String registeredKey = "";
    private int registeredChannel = 0;

    private boolean linked = false;
    private boolean crossDim = false;
    private String partnerDim = "";
    private double lastSignal = 0.0;
    private boolean chunkUnloaded = false;

    public InterdimensionalRadioRelayBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.INTERDIMENSIONAL_RADIO_RELAY.get(), pos, state);
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private void scheduleSelfDeferred(ServerLevel sl) {
        if (!isRemoved()) {
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    public void handlePunchcardInteraction(Player player, ItemStack held) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        PunchcardData card = BrassPunchcardItem.getCardData(held);
        if (card.isBlank()) {
            if (storedKey.isEmpty()) {
                int code = Math.floorMod((int) (sl.getGameTime() * 31L + worldPosition.hashCode()), 9000) + 1000;
                storedKey = "ID-" + code;
                setChanged();
            }
            PunchcardData stamped = new PunchcardData(
                    PunchcardData.SCHEMA_VERSION,
                    PunchcardData.CardKind.PUNCHED,
                    "Interdim: " + storedKey,
                    SYNC_CARD_STRIPE_RGB,
                    List.of(WireValue.ofString(storedKey), WireValue.ofNumber(storedChannel)),
                    2, 0, PunchcardData.CorruptionMode.OFFSET, 0.0
            );
            BrassPunchcardItem.setCardData(held, stamped);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            sl.playSound(null, worldPosition, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.5f, 1.35f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.wireless_key_stamped", storedKey, storedChannel), true);
        } else if (card.kind() == PunchcardData.CardKind.PUNCHED && !card.values().isEmpty()) {
            String cardKey = WirelessTransceiverRegistry.sanitizeKey(card.values().get(0).asString());
            if (!cardKey.isEmpty() && !WirelessTransceiverRegistry.isOpenBandKey(cardKey)) {
                storedKey = cardKey;
                if (card.values().size() >= 2) {
                    storedChannel = WirelessTransceiverRegistry.clampChannel(card.values().get(1).asNumber());
                }
                setChanged();
                syncClient();
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
                sl.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.55f, 1.4f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.wireless_key_paired", storedKey, storedChannel), true);
            }
        }
    }

    private void unregisterFromBus() {
        if (!registeredKey.isEmpty()) {
            List<Runnable> peers = WirelessTransceiverRegistry.unregisterInterdim(
                    registeredDim, registeredKey, registeredChannel, nodeAddr());
            registeredDim = "";
            registeredKey = "";
            registeredChannel = 0;
            for (Runnable r : peers) {
                r.run();
            }
        }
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
                unregisterFromBus();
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
                unregisterFromBus();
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
        String dim = sl.dimension().location().toString();
        String wiredKey = WirelessTransceiverRegistry.sanitizeKey(ctx.getInput("Key").asString());
        String effKey = !wiredKey.isEmpty() ? wiredKey : WirelessTransceiverRegistry.sanitizeKey(storedKey);
        int effCh = (inputConnections.containsKey("Channel") || constantOverrides.containsKey("Channel"))
                ? WirelessTransceiverRegistry.clampChannel(ctx.getInput("Channel").asNumber())
                : storedChannel;

        if (!registeredKey.isEmpty()
                && (!registeredDim.equals(dim) || !registeredKey.equals(effKey) || registeredChannel != effCh)) {
            unregisterFromBus();
        }

        boolean txActive = inputConnections.containsKey("Tx") || constantOverrides.containsKey("Tx")
                || inputConnections.containsKey("Tx_2") || constantOverrides.containsKey("Tx_2")
                || inputConnections.containsKey("Tx_3") || constantOverrides.containsKey("Tx_3")
                || inputConnections.containsKey("Tx_4") || constantOverrides.containsKey("Tx_4");

        List<WireValue> txList = new ArrayList<>(WirelessTransceiverRegistry.INTERDIM_CHANNELS);
        txList.add(ctx.getInput("Tx"));
        txList.add(ctx.getInput("Tx_2"));
        txList.add(ctx.getInput("Tx_3"));
        txList.add(ctx.getInput("Tx_4"));

        Vec3 global = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition));
        Vec3d worldPos = new Vec3d(global.x, global.y, global.z);

        if (!effKey.isEmpty() && !WirelessTransceiverRegistry.isOpenBandKey(effKey)) {
            List<Runnable> peers = WirelessTransceiverRegistry.registerOrUpdateInterdim(
                    dim, effKey, effCh, nodeAddr(), worldPos, txActive, txList, () -> scheduleSelfDeferred(sl));
            registeredDim = dim;
            registeredKey = effKey;
            registeredChannel = effCh;
            for (Runnable r : peers) {
                r.run();
            }
        }

        InterdimReceiveState rx = effKey.isEmpty()
                ? InterdimReceiveState.UNLINKED
                : WirelessTransceiverRegistry.resolveInterdimReceive(dim, effKey, effCh, nodeAddr());

        boolean wasLinked = linked;
        linked = rx.linked();
        crossDim = rx.crossDim();
        partnerDim = rx.partnerDim();
        lastSignal = rx.signalStrength();

        if (wasLinked != linked) {
            BlockState state = getBlockState();
            if (state.hasProperty(InterdimensionalRadioRelayBlock.LINKED)
                    && state.getValue(InterdimensionalRadioRelayBlock.LINKED) != linked) {
                sl.setBlock(worldPosition, state.setValue(InterdimensionalRadioRelayBlock.LINKED, linked), Block.UPDATE_CLIENTS);
            }
            syncClient();
        }

        boolean changed = false;
        changed |= putOut("Rx", rx.rxChannels().get(0));
        changed |= putOut("Rx_2", rx.rxChannels().get(1));
        changed |= putOut("Rx_3", rx.rxChannels().get(2));
        changed |= putOut("Rx_4", rx.rxChannels().get(3));
        changed |= putOut("Linked", WireValue.ofBoolean(linked));
        changed |= putOut("SignalStrength", WireValue.ofNumber(lastSignal));
        changed |= putOut("CrossDim", WireValue.ofBoolean(crossDim));
        changed |= putOut("PartnerDim", WireValue.ofString(partnerDim));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Interdimensional Radio Relay"; }
    @Override public String getExtraStatusBadge(int slot) {
        if (!linked) return "[SEARCHING]";
        return crossDim ? "[CROSS-DIM]" : "[LINKED]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Interdimensional Radio Relay").withStyle(ChatFormatting.LIGHT_PURPLE));
        String keyLabel = registeredKey.isEmpty() ? (storedKey.isEmpty() ? "<unset — right-click w/ Punchcard>" : storedKey) : registeredKey;
        tooltip.add(Component.literal("    Key: " + keyLabel + " · Ch: " + storedChannel)
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Status: " + (linked
                        ? String.format(Locale.ROOT, "LINKED (%s, %.0f%%)", partnerDim, lastSignal * 100.0)
                        : "SEARCHING"))
                .withStyle(linked ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        if (!storedKey.isEmpty()) tag.putString("WirelessKey", storedKey);
        if (storedChannel != 0) tag.putInt("WirelessChannel", storedChannel);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        storedKey = tag.contains("WirelessKey") ? WirelessTransceiverRegistry.sanitizeKey(tag.getString("WirelessKey")) : "";
        storedChannel = tag.contains("WirelessChannel") ? WirelessTransceiverRegistry.clampChannel(tag.getInt("WirelessChannel")) : 0;
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        if (!storedKey.isEmpty()) tag.putString("WirelessKey", storedKey);
        tag.putInt("WirelessChannel", storedChannel);
        tag.putBoolean("Linked", linked);
        tag.putBoolean("CrossDim", crossDim);
        if (!partnerDim.isEmpty()) tag.putString("PartnerDim", partnerDim);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        storedKey = tag.contains("WirelessKey") ? WirelessTransceiverRegistry.sanitizeKey(tag.getString("WirelessKey")) : "";
        storedChannel = tag.contains("WirelessChannel") ? WirelessTransceiverRegistry.clampChannel(tag.getInt("WirelessChannel")) : 0;
        linked = tag.getBoolean("Linked");
        crossDim = tag.getBoolean("CrossDim");
        partnerDim = tag.getString("PartnerDim");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}
