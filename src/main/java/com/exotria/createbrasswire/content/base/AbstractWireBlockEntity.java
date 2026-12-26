package com.exotria.createbrasswire.content.base;

import com.exotria.createbrasswire.client.render.ClientWireRegistry;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireLinkMode;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Base {@link BlockEntity} for all Create: Brasswire nodes.
 *
 * <p>Stores input connections strictly as relative {@link GridPos} offsets on the receiver so
 * circuits survive schematics, contraption assembly/disassembly, and Sable sublevel motion.
 */
public abstract class AbstractWireBlockEntity extends BlockEntity implements WireNode {

    private static final int VISUAL_SYNC_MIN_INTERVAL_TICKS = 4; // <= 5 Hz visual sync

    protected final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    protected final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    protected final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    protected final Map<String, WireValue> outputs = new LinkedHashMap<>();

    protected String customLabel = "";
    private long lastVisualSyncTick = Long.MIN_VALUE;

    protected AbstractWireBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
    }

    public String getCustomLabel() {
        return customLabel;
    }

    public void setCustomLabel(String label) {
        String clean = WireValue.truncateString(label == null ? "" : label.trim(), 48);
        if (!Objects.equals(this.customLabel, clean)) {
            this.customLabel = clean;
            syncToClientsImmediate();
        }
    }

    @Override
    public WireValue getOutputValue(String portId) {
        WireValue v = outputs.get(portId);
        if (v != null) {
            return v;
        }
        PortSpec spec = findPort(portId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    protected boolean setOutputValue(String portId, WireValue newValue) {
        WireValue sanitized = newValue == null ? WireValue.ZERO : newValue;
        WireValue prev = outputs.put(portId, sanitized);
        return !Objects.equals(prev, sanitized);
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(inputConnections);
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) {
        return cachedInputs.get(inputPortId);
    }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) {
            cachedInputs.remove(inputPortId);
        } else {
            cachedInputs.put(inputPortId, value);
        }
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) {
        return constantOverrides.get(inputPortId);
    }

    public Map<String, WireValue> getConstantOverrides() {
        return Collections.unmodifiableMap(constantOverrides);
    }

    public void setConstantOverride(String inputPortId, WireValue value) {
        if (value == null) {
            constantOverrides.remove(inputPortId);
        } else {
            constantOverrides.put(inputPortId, value);
        }
        markDirtyAndSchedule();
        syncToClientsImmediate();
    }

    public void setConnection(String inputPortId, WireConnection connection) {
        if (connection == null) {
            inputConnections.remove(inputPortId);
            cachedInputs.remove(inputPortId);
        } else {
            inputConnections.put(inputPortId, connection);
        }
        registerInHost();
        markDirtyAndSchedule();
        syncToClientsImmediate();
    }

    public boolean removeConnection(String inputPortId) {
        WireConnection removed = inputConnections.remove(inputPortId);
        cachedInputs.remove(inputPortId);
        if (removed != null) {
            registerInHost();
            markDirtyAndSchedule();
            syncToClientsImmediate();
            return true;
        }
        return false;
    }

    /**
     * Internal prune callback invoked by {@link LevelWireGraphHost} when a loaded remote endpoint is gone.
     */
    public void removeConnectionInternal(String inputPortId) {
        if (inputConnections.remove(inputPortId) != null) {
            cachedInputs.remove(inputPortId);
            setChanged();
            syncToClientsImmediate();
        }
    }

    /**
     * Hook invoked after {@link com.exotria.createbrasswire.core.graph.WireGraphEngine} evaluates this node
     * and detects output changes.
     */
    public void onGraphOutputsUpdated() {
        setChanged();
        syncVisualThrottled();
    }

    public void markDirtyAndSchedule() {
        setChanged();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().scheduleDirty(PosUtil.toGrid(worldPosition));
        }
    }

    public void notifyOutputsChanged() {
        setChanged();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(PosUtil.toGrid(worldPosition));
        }
    }

    protected void registerInHost() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNode(PosUtil.toGrid(worldPosition), this);
        }
    }

    protected void unregisterFromHost() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(PosUtil.toGrid(worldPosition));
        }
    }

    public void syncToClientsImmediate() {
        setChanged();
        if (level != null && !level.isClientSide) {
            lastVisualSyncTick = level.getGameTime();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public void syncVisualThrottled() {
        if (level == null || level.isClientSide) {
            return;
        }
        long now = level.getGameTime();
        if (lastVisualSyncTick == Long.MIN_VALUE || now - lastVisualSyncTick >= VISUAL_SYNC_MIN_INTERVAL_TICKS) {
            lastVisualSyncTick = now;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public String getInspectTitle() {
        return customLabel.isEmpty() ? getBlockState().getBlock().getName().getString() : customLabel;
    }

    public String getExtraStatusBadge() {
        return "";
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) {
            if (level.isClientSide) {
                ClientWireRegistry.register(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost host = LevelWireGraphHost.get(sl);
                host.engine().registerNode(PosUtil.toGrid(worldPosition), this);
                host.engine().scheduleDirty(PosUtil.toGrid(worldPosition));
            }
        }
    }

    @Override
    public void setRemoved() {
        if (level != null) {
            if (level.isClientSide) {
                ClientWireRegistry.unregister(level, worldPosition);
            } else {
                unregisterFromHost();
            }
        }
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        if (level != null && level.isClientSide) {
            ClientWireRegistry.unregister(level, worldPosition);
        }
        super.onChunkUnloaded();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!customLabel.isEmpty()) {
            tag.putString("Label", customLabel);
        }

        if (!inputConnections.isEmpty()) {
            ListTag connList = new ListTag();
            for (Map.Entry<String, WireConnection> entry : inputConnections.entrySet()) {
                WireConnection c = entry.getValue();
                CompoundTag ct = new CompoundTag();
                ct.putString("InPort", entry.getKey());
                ct.putInt("Ox", c.sourceOffset().x());
                ct.putInt("Oy", c.sourceOffset().y());
                ct.putInt("Oz", c.sourceOffset().z());
                ct.putString("SrcPort", c.sourcePort());
                ct.putInt("Color", c.colorRgb());
                ct.putString("Mode", c.linkMode().serializedName());
                if (c.linkMode() == WireLinkMode.CROSS_FRAME && c.absoluteSourcePos() != null) {
                    ct.putString("Dim", c.dimensionId());
                    ct.putInt("Ax", c.absoluteSourcePos().x());
                    ct.putInt("Ay", c.absoluteSourcePos().y());
                    ct.putInt("Az", c.absoluteSourcePos().z());
                }
                connList.add(ct);
            }
            tag.put("Connections", connList);
        }

        if (!cachedInputs.isEmpty()) {
            CompoundTag cachedTag = new CompoundTag();
            for (Map.Entry<String, WireValue> entry : cachedInputs.entrySet()) {
                cachedTag.put(entry.getKey(), WireValueCodecs.toTag(entry.getValue()));
            }
            tag.put("CachedInputs", cachedTag);
        }

        if (!constantOverrides.isEmpty()) {
            CompoundTag constTag = new CompoundTag();
            for (Map.Entry<String, WireValue> entry : constantOverrides.entrySet()) {
                constTag.put(entry.getKey(), WireValueCodecs.toTag(entry.getValue()));
            }
            tag.put("Constants", constTag);
        }

        if (!outputs.isEmpty()) {
            CompoundTag outTag = new CompoundTag();
            for (Map.Entry<String, WireValue> entry : outputs.entrySet()) {
                outTag.put(entry.getKey(), WireValueCodecs.toTag(entry.getValue()));
            }
            tag.put("Outputs", outTag);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        customLabel = tag.getString("Label");

        inputConnections.clear();
        if (tag.contains("Connections", Tag.TAG_LIST)) {
            ListTag connList = tag.getList("Connections", Tag.TAG_COMPOUND);
            for (int i = 0; i < connList.size(); i++) {
                CompoundTag ct = connList.getCompound(i);
                String inPort = ct.getString("InPort");
                GridPos offset = new GridPos(ct.getInt("Ox"), ct.getInt("Oy"), ct.getInt("Oz"));
                String srcPort = ct.getString("SrcPort");
                int color = ct.getInt("Color");
                WireLinkMode mode = WireLinkMode.byName(ct.getString("Mode"));
                String dim = ct.getString("Dim");
                GridPos abs = mode == WireLinkMode.CROSS_FRAME && ct.contains("Ax")
                        ? new GridPos(ct.getInt("Ax"), ct.getInt("Ay"), ct.getInt("Az"))
                        : null;
                inputConnections.put(inPort, new WireConnection(offset, srcPort, color, mode, dim, abs));
            }
        }

        cachedInputs.clear();
        if (tag.contains("CachedInputs", Tag.TAG_COMPOUND)) {
            CompoundTag cachedTag = tag.getCompound("CachedInputs");
            for (String k : cachedTag.getAllKeys()) {
                cachedInputs.put(k, WireValueCodecs.fromTag(cachedTag.getCompound(k)));
            }
        }

        constantOverrides.clear();
        if (tag.contains("Constants", Tag.TAG_COMPOUND)) {
            CompoundTag constTag = tag.getCompound("Constants");
            for (String k : constTag.getAllKeys()) {
                constantOverrides.put(k, WireValueCodecs.fromTag(constTag.getCompound(k)));
            }
        }

        outputs.clear();
        if (tag.contains("Outputs", Tag.TAG_COMPOUND)) {
            CompoundTag outTag = tag.getCompound("Outputs");
            for (String k : outTag.getAllKeys()) {
                outputs.put(k, WireValueCodecs.fromTag(outTag.getCompound(k)));
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
