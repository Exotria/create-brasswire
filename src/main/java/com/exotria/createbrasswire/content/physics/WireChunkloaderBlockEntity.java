package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.physics.CreativePhysicsLogic;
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
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.world.chunk.TicketController;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Creative / Admin-only {@code Wired Chunkloader} block entity using NeoForge's official
 * {@link TicketController} with strict radius, per-dimension caps, and zero-leak cleanup.
 */
public class WireChunkloaderBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity {

    public static final TicketController TICKET_CONTROLLER = new TicketController(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "wire_chunkloader")
    );

    private static final Map<String, Set<BlockPos>> ACTIVE_BY_DIM = new HashMap<>();

    public static void clearDimension(String dimId) {
        if (dimId != null) {
            ACTIVE_BY_DIM.remove(dimId);
        }
    }

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Enable", 0.0),
            PortSpec.numberInput("Radius", 0.0),

            PortSpec.numberOutput("Active"),
            PortSpec.numberOutput("LoadedChunks"),
            PortSpec.numberOutput("Fault"),
            PortSpec.stringOutput("FaultReason")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();
    private final Set<ChunkPos> forcedChunks = new HashSet<>();

    private boolean active = false;
    private boolean fault = false;
    private String faultReason = "";
    private boolean chunkUnloaded = false;

    public WireChunkloaderBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_CHUNKLOADER.get(), pos, state);
    }

    private void releaseAllTickets(ServerLevel sl) {
        if (!forcedChunks.isEmpty()) {
            for (ChunkPos cp : forcedChunks) {
                TICKET_CONTROLLER.forceChunk(sl, worldPosition, cp.x, cp.z, false, true);
            }
            forcedChunks.clear();
        }
        String dim = sl.dimension().location().toString();
        Set<BlockPos> set = ACTIVE_BY_DIM.get(dim);
        if (set != null) {
            set.remove(worldPosition);
            if (set.isEmpty()) {
                ACTIVE_BY_DIM.remove(dim);
            }
        }
        active = false;
    }

    private void applyTickets(ServerLevel sl, boolean wantEnable, int reqRadius) {
        if (!wantEnable) {
            releaseAllTickets(sl);
            fault = false;
            faultReason = "";
            syncActiveBlockState(sl, false);
            return;
        }
        boolean allowed = !BrasswireConfig.SERVER_SPEC.isLoaded() || BrasswireConfig.SERVER.enableWireChunkloader.get();
        if (!allowed) {
            releaseAllTickets(sl);
            fault = true;
            faultReason = "CHUNKLOADER_DISABLED";
            syncActiveBlockState(sl, false);
            return;
        }

        int maxPerDim = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.maxActiveChunkloadersPerDimension.get()
                : 16;
        String dim = sl.dimension().location().toString();
        Set<BlockPos> activeSet = ACTIVE_BY_DIM.computeIfAbsent(dim, k -> new HashSet<>());
        if (!activeSet.contains(worldPosition) && activeSet.size() >= maxPerDim) {
            releaseAllTickets(sl);
            fault = true;
            faultReason = "DIM_LIMIT_REACHED";
            syncActiveBlockState(sl, false);
            return;
        }

        int maxRad = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.maxChunkloaderRadius.get()
                : CreativePhysicsLogic.DEFAULT_MAX_CHUNKLOADER_RADIUS;
        int radius = CreativePhysicsLogic.clampChunkloaderRadius(reqRadius, maxRad);

        ChunkPos center = new ChunkPos(worldPosition);
        Set<ChunkPos> desired = new HashSet<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                desired.add(new ChunkPos(center.x + dx, center.z + dz));
            }
        }

        // Release stale chunks not in desired
        for (ChunkPos old : Set.copyOf(forcedChunks)) {
            if (!desired.contains(old)) {
                TICKET_CONTROLLER.forceChunk(sl, worldPosition, old.x, old.z, false, true);
                forcedChunks.remove(old);
            }
        }
        // Add new chunks
        for (ChunkPos cp : desired) {
            if (forcedChunks.add(cp)) {
                TICKET_CONTROLLER.forceChunk(sl, worldPosition, cp.x, cp.z, true, true);
            }
        }
        activeSet.add(worldPosition.immutable());
        active = !forcedChunks.isEmpty();
        fault = false;
        faultReason = "";
        syncActiveBlockState(sl, active);
    }

    private void syncActiveBlockState(ServerLevel sl, boolean nowActive) {
        BlockState st = getBlockState();
        if (st.hasProperty(WireChunkloaderBlock.ACTIVE) && st.getValue(WireChunkloaderBlock.ACTIVE) != nowActive) {
            sl.setBlock(worldPosition, st.setValue(WireChunkloaderBlock.ACTIVE, nowActive), Block.UPDATE_ALL);
        }
    }

    private boolean updateOutputs() {
        boolean changed = false;
        changed |= putOut("Active", WireValue.ofNumber(active ? 1.0 : 0.0));
        changed |= putOut("LoadedChunks", WireValue.ofNumber(forcedChunks.size()));
        changed |= putOut("Fault", WireValue.ofNumber(fault ? 1.0 : 0.0));
        changed |= putOut("FaultReason", WireValue.ofString(faultReason));
        return changed;
    }

    private boolean putOut(String name, WireValue next) { return !Objects.equals(outputs.put(name, next), next); }
    private NodeAddr nodeAddr() { return NodeAddr.of(PosUtil.toGrid(worldPosition), 0); }
    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level == null) return;
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
        } else if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
        }
    }
    @Override public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                releaseAllTickets(sl);
                LevelWireGraphHost.get(sl).engine().unloadNode(nodeAddr());
            }
        }
        super.onChunkUnloaded();
    }
    @Override public void setRemoved() {
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl && !chunkUnloaded) {
                releaseAllTickets(sl);
                LevelWireGraphHost.get(sl).engine().unregisterNode(nodeAddr());
            }
        }
        super.setRemoved();
    }
    @Override public void transform(BlockEntity be, StructureTransform transform) {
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
        if (inputConnections.remove(id) != null) { cachedInputs.remove(id); setChanged(); syncClient(); return true; }
        return false;
    }
    @Override public void removeConnectionInternal(int slot, String id) {
        if (inputConnections.remove(id) != null) { cachedInputs.remove(id); setChanged(); syncClient(); }
    }
    @Override public boolean evaluate(WireEvaluationContext ctx) {
        if (level instanceof ServerLevel sl) {
            boolean wantEnable = ctx.getInput("Enable").asBoolean();
            int reqRad = (int) Math.round(ctx.getInput("Radius").asNumber());
            applyTickets(sl, wantEnable, reqRad);
        }
        return updateOutputs();
    }
    @Override public String getInspectTitle(int slot) { return "Wired Chunkloader [Admin]"; }
    @Override public String getExtraStatusBadge(int slot) { return fault ? "[FAULT:" + faultReason + "]" : (active ? "[" + forcedChunks.size() + " CHUNKS]" : "[IDLE]"); }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }
    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}
