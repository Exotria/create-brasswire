package com.exotria.createbrasswire.content.bus;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.bus.LocalGroupBusRegistry;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Event-driven {@code Optical Brass Conduit} block entity ({@code 0} idle TPS).
 *
 * <p>Bridges 8 typed {@code ANY} channels ({@code Tx_1..4} Simple, {@code [Adv] Tx_5..8}) across
 * any conduits sharing the same {@code BusId} within {@code Radius (4..64m)} using deferred
 * graph scheduling so circular trunks never recurse synchronously.
 */
public class OpticalBrassConduitBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.stringInput("BusId"),
            PortSpec.anyInput("Tx_1"),
            PortSpec.anyInput("Tx_2"),
            PortSpec.anyInput("Tx_3"),
            PortSpec.anyInput("Tx_4"),
            PortSpec.anyInput("Tx_5").asAdvanced(),
            PortSpec.anyInput("Tx_6").asAdvanced(),
            PortSpec.anyInput("Tx_7").asAdvanced(),
            PortSpec.anyInput("Tx_8").asAdvanced(),
            PortSpec.numberInput("Radius", LocalGroupBusRegistry.DEFAULT_RADIUS).asAdvanced(),

            PortSpec.numberOutput("LinkedPeers"),
            PortSpec.anyOutput("Rx_1"),
            PortSpec.anyOutput("Rx_2"),
            PortSpec.anyOutput("Rx_3"),
            PortSpec.anyOutput("Rx_4"),
            PortSpec.anyOutput("Rx_5").asAdvanced(),
            PortSpec.anyOutput("Rx_6").asAdvanced(),
            PortSpec.anyOutput("Rx_7").asAdvanced(),
            PortSpec.anyOutput("Rx_8").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private String busId = "main";
    private double radius = LocalGroupBusRegistry.DEFAULT_RADIUS;
    private int linkedPeers = 0;
    private boolean chunkUnloaded = false;

    public OpticalBrassConduitBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.OPTICAL_BRASS_CONDUIT.get(), pos, state);
    }

    private String registryNodeId() {
        return worldPosition.getX() + "," + worldPosition.getY() + "," + worldPosition.getZ();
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
                LocalGroupBusRegistry.removeConduit(sl.dimension().location().toString(), registryNodeId());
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
                LocalGroupBusRegistry.removeConduit(sl.dimension().location().toString(), registryNodeId());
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
        String rawId = ctx.getInput("BusId").asString().trim();
        busId = rawId.isEmpty() ? "main" : rawId;
        radius = LocalGroupBusRegistry.clampRadius(ctx.getInput("Radius").asNumber());

        WireValue[] tx = new WireValue[LocalGroupBusRegistry.CONDUIT_CHANNELS];
        for (int i = 0; i < LocalGroupBusRegistry.CONDUIT_CHANNELS; i++) {
            String port = "Tx_" + (i + 1);
            if (inputConnections.containsKey(port) || constantOverrides.containsKey(port)) {
                tx[i] = ctx.getInput(port);
            }
        }

        Vec3 globalPos = SableHelper.projectToGlobal(sl, worldPosition);
        Vec3d pos3 = new Vec3d(globalPos.x, globalPos.y, globalPos.z);
        String dim = sl.dimension().location().toString();
        String selfId = registryNodeId();

        LocalGroupBusRegistry.upsertConduit(dim, new LocalGroupBusRegistry.ConduitEntry(
                selfId, busId, pos3, radius, tx, () -> scheduleSelfDeferred(sl)
        ));

        LocalGroupBusRegistry.ConduitSample sample = LocalGroupBusRegistry.sampleConduit(dim, selfId, busId, pos3, radius);
        linkedPeers = sample.linkedPeers();

        boolean changed = false;
        changed |= putOut("LinkedPeers", WireValue.ofNumber(linkedPeers));
        for (int i = 0; i < LocalGroupBusRegistry.CONDUIT_CHANNELS; i++) {
            changed |= putOut("Rx_" + (i + 1), sample.rx()[i]);
        }
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Optical Brass Conduit [" + busId + "]"; }
    @Override public String getExtraStatusBadge(int slot) { return "[PEERS=" + linkedPeers + "]"; }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Optical Brass Conduit").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Bus: '" + busId + "' · Linked Peers: " + linkedPeers)
                .withStyle(linkedPeers > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putString("BusId", busId);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("BusId")) busId = tag.getString("BusId");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putString("BusId", busId);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }
    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        if (tag.contains("BusId")) busId = tag.getString("BusId");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}
