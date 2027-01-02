package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.ContactSensorLogic;
import com.exotria.createbrasswire.core.sensor.ContactSensorLogic.ContactSample;
import com.exotria.createbrasswire.core.sensor.ContactSensorLogic.LatchState;
import com.exotria.createbrasswire.core.value.TargetRef;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Block entity for the Redstone-silent {@link BrassTripwireHookBlock}.
 */
public class BrassTripwireHookBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("HoldTicks", ContactSensorLogic.DEFAULT_HOLD_TICKS),
            PortSpec.numberInput("ClearLatch", 0.0).asAdvanced(),

            PortSpec.numberOutput("Triggered"),
            PortSpec.numberOutput("Count"),
            PortSpec.targetOutput("Occupant"),
            PortSpec.stringOutput("LastName"),
            PortSpec.numberOutput("IsPlayer"),
            PortSpec.numberOutput("IsHostile"),
            PortSpec.numberOutput("TripDistance"),
            PortSpec.numberOutput("Intact"),
            PortSpec.numberOutput("TotalItemCount").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();
    private final LatchState latch = new LatchState();

    private int holdTicks = ContactSensorLogic.DEFAULT_HOLD_TICKS;
    private boolean intact = false;
    private boolean prevClearLatch = false;
    private boolean chunkUnloaded = false;

    public BrassTripwireHookBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_TRIPWIRE_HOOK.get(), pos, state);
        if (state.hasProperty(BrassTripwireHookBlock.ATTACHED)) {
            this.intact = state.getValue(BrassTripwireHookBlock.ATTACHED);
        }
    }

    public void setIntact(ServerLevel level, boolean newIntact) {
        if (intact != newIntact) {
            intact = newIntact;
            setChanged();
            pushOutputs(level);
        }
    }

    public void onWireTripped(ServerLevel level, List<Entity> entities, double distanceBlocks) {
        ContactSample sample = BrassPressurePlateBlockEntity.sampleEntities(level, entities, distanceBlocks);
        latch.recordContact(sample, holdTicks);
        BlockState state = getBlockState();
        if (state.hasProperty(BrassTripwireHookBlock.POWERED) && !state.getValue(BrassTripwireHookBlock.POWERED)) {
            level.setBlock(worldPosition, state.setValue(BrassTripwireHookBlock.POWERED, true), Block.UPDATE_CLIENTS);
        }
        if (!level.getBlockTicks().hasScheduledTick(worldPosition, state.getBlock())) {
            level.scheduleTick(worldPosition, state.getBlock(), 4);
        }
        pushOutputs(level);
    }

    public boolean tickVacant(int deltaTicks) {
        boolean expired = latch.tickWhenVacant(deltaTicks);
        if (level instanceof ServerLevel sl && (expired || !latch.isPhysicallyOccupied())) {
            pushOutputs(sl);
        }
        return latch.isOutputActive();
    }

    private void pushOutputs(ServerLevel sl) {
        if (writeOutputsFromLatch()) {
            setChanged();
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(addr);
        }
    }

    private boolean writeOutputsFromLatch() {
        boolean changed = false;
        changed |= setOut("Triggered", WireValue.ofBoolean(latch.isOutputActive()));
        changed |= setOut("Count", WireValue.ofNumber(latch.liveCount()));
        changed |= setOut("Occupant", WireValue.ofTarget(latch.occupant()));
        changed |= setOut("LastName", WireValue.ofString(latch.lastName()));
        changed |= setOut("IsPlayer", WireValue.ofBoolean(latch.isPlayer()));
        changed |= setOut("IsHostile", WireValue.ofBoolean(latch.isHostile()));
        changed |= setOut("TripDistance", WireValue.ofNumber(latch.tripDistance()));
        changed |= setOut("Intact", WireValue.ofBoolean(intact));
        changed |= setOut("TotalItemCount", WireValue.ofNumber(latch.totalItemCount()));
        return changed;
    }

    private boolean setOut(String portId, WireValue value) {
        WireValue prev = outputs.get(portId);
        if (Objects.equals(prev, value)) {
            return false;
        }
        outputs.put(portId, value);
        return true;
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                if (getBlockState().hasProperty(BrassTripwireHookBlock.ATTACHED)) {
                    intact = getBlockState().getValue(BrassTripwireHookBlock.ATTACHED);
                }
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
                LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
                LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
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

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) return;
        boolean changed = OffsetTransformUtil.transformConnectionMap(
                inputConnections,
                offset -> PosUtil.toGrid(transform.applyWithoutOffset(PosUtil.toBlock(offset))),
                vec -> {
                    net.minecraft.world.phys.Vec3 r = transform.applyWithoutOffsetUncentered(
                            new net.minecraft.world.phys.Vec3(vec.x(), vec.y(), vec.z()));
                    return new com.exotria.createbrasswire.core.value.Vec3d(r.x, r.y, r.z);
                }
        );
        if (changed) {
            setChanged();
            syncClient();
        }
    }

    // ---- IWireNode ----

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        WireValue v = outputs.get(outputPortId);
        if (v != null) return v;
        PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(inputConnections);
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) { return cachedInputs.get(inputPortId); }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) cachedInputs.remove(inputPortId);
        else cachedInputs.put(inputPortId, value);
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) { return constantOverrides.get(inputPortId); }

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        if (connection == null) {
            inputConnections.remove(inputPortId);
            cachedInputs.remove(inputPortId);
        } else {
            inputConnections.put(inputPortId, connection);
        }
        if (level instanceof ServerLevel sl) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
        }
        setChanged();
        syncClient();
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        WireConnection rem = inputConnections.remove(inputPortId);
        cachedInputs.remove(inputPortId);
        if (rem != null) {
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

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        holdTicks = ContactSensorLogic.clampHoldTicks(context.getInput("HoldTicks").asNumber());
        boolean clearHigh = context.getInput("ClearLatch").asBoolean();
        boolean risingClear = clearHigh && !prevClearLatch;
        prevClearLatch = clearHigh;
        if (risingClear && latch.clearLatch()) {
            setChanged();
        }
        return writeOutputsFromLatch();
    }

    @Override
    public String getInspectTitle(int slot) { return "Brass Tripwire Hook"; }

    @Override
    public String getExtraStatusBadge(int slot) {
        return intact ? "[Intact]" : "[Unstrung]";
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("HoldTicks", holdTicks);
        tag.putBoolean("Intact", intact);
        tag.putInt("HoldRem", latch.holdRemaining());
        tag.putString("LastName", latch.lastName());
        tag.putBoolean("IsPlayer", latch.isPlayer());
        tag.putBoolean("IsHostile", latch.isHostile());
        tag.putDouble("TripDist", latch.tripDistance());
        tag.putInt("ItemCount", latch.totalItemCount());
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        if (!constantOverrides.isEmpty()) {
            tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        }
        if (!cachedInputs.isEmpty()) {
            tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        holdTicks = tag.contains("HoldTicks")
                ? ContactSensorLogic.clampHoldTicks(tag.getInt("HoldTicks"))
                : ContactSensorLogic.DEFAULT_HOLD_TICKS;
        intact = tag.getBoolean("Intact");
        latch.restore(
                false, tag.getInt("HoldRem"), 0, tag.getInt("ItemCount"),
                TargetRef.EMPTY, tag.getString("LastName"),
                tag.getBoolean("IsPlayer"), tag.getBoolean("IsHostile"), tag.getDouble("TripDist")
        );
        inputConnections.clear();
        constantOverrides.clear();
        cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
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
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider registries) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, registries);
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Brass Tripwire Hook ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(intact ? "[INTACT]" : "[UNSTRUNG]")
                        .withStyle(intact ? ChatFormatting.GREEN : ChatFormatting.RED)));
        if (latch.isOutputActive() && !latch.lastName().isEmpty()) {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Tripped by %s @ %.1fm", latch.lastName(), latch.tripDistance()))
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.literal("    Redstone-Silent (Click w/ Spun Brass Wire to string)")
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }
}
