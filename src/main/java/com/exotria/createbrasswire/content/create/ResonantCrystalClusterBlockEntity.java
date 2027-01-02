package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.kinetic.ResonantResourceLogic;
import com.exotria.createbrasswire.core.kinetic.ResonantResourceLogic.HarvestOutcome;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Wireable node for {@link ResonantCrystalClusterBlock}.
 *
 * <p>Intentionally exposes only {@code Harvest} (in) and {@code Mature} (out) — never
 * {@code Aligned} — so players compute alignment directly using
 * {@code Brass Chronometer → Modulo(2400) → Less or Equal(60)}.
 */
public class ResonantCrystalClusterBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity {

    private static final int SCHEMA_VERSION = 1;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Harvest", 0.0),
            PortSpec.numberOutput("Mature")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private boolean lastHarvestHigh = false;
    private boolean lastMatureOut = false;
    private boolean outputInit = false;
    private boolean chunkUnloaded = false;

    public ResonantCrystalClusterBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RESONANT_CRYSTAL_CLUSTER.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        BlockState state = getBlockState();
        boolean shouldAlign = ResonantResourceLogic.isWindowAligned(sl.getGameTime());
        if (state.hasProperty(ResonantCrystalClusterBlock.ALIGNED)
                && state.getValue(ResonantCrystalClusterBlock.ALIGNED) != shouldAlign) {
            sl.setBlock(worldPosition, state.setValue(ResonantCrystalClusterBlock.ALIGNED, shouldAlign), Block.UPDATE_CLIENTS);
        }
        refreshMatureOutput();
    }

    public void refreshMatureOutput() {
        boolean mature = isMature();
        if (!outputInit || mature != lastMatureOut) {
            outputInit = true;
            lastMatureOut = mature;
            outputs.put("Mature", WireValue.ofBoolean(mature));
            setChanged();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
    }

    private boolean isMature() {
        BlockState state = getBlockState();
        return state.hasProperty(ResonantCrystalClusterBlock.AGE)
                && state.getValue(ResonantCrystalClusterBlock.AGE) >= ResonantResourceLogic.MAX_CLUSTER_AGE;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean high = context.getInput("Harvest").asBoolean();
        boolean risingEdge = high && !lastHarvestHigh;
        lastHarvestHigh = high;

        if (risingEdge && level instanceof ServerLevel sl) {
            HarvestOutcome outcome = ResonantResourceLogic.evaluateWiredHarvest(isMature(), true, sl.getGameTime());
            if (outcome != HarvestOutcome.NONE) {
                performWiredHarvest(sl, outcome);
            }
        }
        setChanged();
        return false;
    }

    private void performWiredHarvest(ServerLevel sl, HarvestOutcome outcome) {
        BlockState state = getBlockState();
        boolean pureBoost = outcome == HarvestOutcome.PRISTINE_SHARD
                && ResonantCrystalClusterBlock.hasPureAdjacentField(sl, worldPosition);
        ItemStack drop = outcome == HarvestOutcome.PRISTINE_SHARD
                ? new ItemStack(ModItems.PRISTINE_RESONANT_SHARD.get(), pureBoost ? 2 : 1)
                : new ItemStack(ModItems.RESONANT_SHARD.get(), 1);

        // Reset cluster back to age 0
        boolean aligned = ResonantResourceLogic.isWindowAligned(sl.getGameTime());
        sl.setBlock(worldPosition, state.setValue(ResonantCrystalClusterBlock.AGE, 0)
                .setValue(ResonantCrystalClusterBlock.ALIGNED, aligned), Block.UPDATE_CLIENTS);

        // Prefer inserting directly into an adjacent inventory below/side, otherwise pop cleanly upward
        ItemStack remaining = drop.copy();
        for (Direction dir : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos adj = worldPosition.relative(dir);
            if (!sl.isLoaded(adj)) {
                continue;
            }
            IItemHandler handler = sl.getCapability(Capabilities.ItemHandler.BLOCK, adj, dir.getOpposite());
            if (handler != null) {
                remaining = ItemHandlerHelper.insertItem(handler, remaining, false);
                if (remaining.isEmpty()) {
                    break;
                }
            }
        }
        if (!remaining.isEmpty()) {
            Containers.dropItemStack(sl, worldPosition.getX() + 0.5, worldPosition.getY() + 0.9, worldPosition.getZ() + 0.5, remaining);
        }

        if (outcome == HarvestOutcome.PRISTINE_SHARD) {
            sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0f, 1.35f);
        } else {
            sl.playSound(null, worldPosition, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 0.8f, 1.0f);
        }
        refreshMatureOutput();
    }

    // ---- Lifecycle ----

    @Override
    public void onLoad() {
        super.onLoad();
        chunkUnloaded = false;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
                LevelWireGraphHost host = LevelWireGraphHost.get(sl);
                host.engine().registerNodeWithGrace(addr, this);
                host.engine().scheduleDirty(addr);
                refreshMatureOutput();
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().unloadNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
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
                LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
        super.setRemoved();
    }

    // ---- IWireNode ----

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        WireValue v = outputs.get(outputPortId);
        if (v != null) {
            return v;
        }
        PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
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

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        if (connection == null) {
            inputConnections.remove(inputPortId);
            cachedInputs.remove(inputPortId);
        } else {
            inputConnections.put(inputPortId, connection);
        }
        registerInWireHost();
        setChanged();
        syncClient();
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        WireConnection rem = inputConnections.remove(inputPortId);
        cachedInputs.remove(inputPortId);
        if (rem != null) {
            registerInWireHost();
            setChanged();
            syncClient();
            return true;
        }
        return false;
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        if (inputConnections.remove(inputPortId) != null) {
            cachedInputs.remove(inputPortId);
            setChanged();
            syncClient();
        }
    }

    private void registerInWireHost() {
        if (level instanceof ServerLevel sl) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
        }
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public String getInspectTitle(int slot) {
        return "Resonant Crystal Cluster";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        int age = getBlockState().hasProperty(ResonantCrystalClusterBlock.AGE)
                ? getBlockState().getValue(ResonantCrystalClusterBlock.AGE)
                : 0;
        if (age >= ResonantResourceLogic.MAX_CLUSTER_AGE) {
            return "[Mature | Aligns %2400 <= 60]";
        }
        return "[Growing " + age + "/" + ResonantResourceLogic.MAX_CLUSTER_AGE + "]";
    }

    // ---- Persistence & sync ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("ClusterVer", SCHEMA_VERSION);
        tag.putBoolean("LastHarvest", lastHarvestHigh);
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        if (!constantOverrides.isEmpty()) {
            tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        }
        if (!cachedInputs.isEmpty()) {
            tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
        }
        if (!outputs.isEmpty()) {
            tag.put("Outputs", AbstractWireBlockEntity.writeValueMapTag(outputs));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        lastHarvestHigh = tag.getBoolean("LastHarvest");
        inputConnections.clear();
        constantOverrides.clear();
        cachedInputs.clear();
        outputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
        AbstractWireBlockEntity.readValueMapTag(tag, "Outputs", outputs);
        outputInit = false;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override
    public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(
            net.minecraft.network.Connection net,
            net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket pkt,
            HolderLookup.Provider registries
    ) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, registries);
        }
    }

    // ---- Schematicannon transform ----

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) {
            return;
        }
        boolean changed = OffsetTransformUtil.transformConnectionMap(
                inputConnections,
                offset -> PosUtil.toGrid(transform.applyWithoutOffset(PosUtil.toBlock(offset))),
                vec -> {
                    Vec3 r = transform.applyWithoutOffsetUncentered(new Vec3(vec.x(), vec.y(), vec.z()));
                    return new Vec3d(r.x, r.y, r.z);
                }
        );
        if (changed) {
            setChanged();
            syncClient();
        }
    }
}
