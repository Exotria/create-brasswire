package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.physics.DockingAndWinchMath;
import com.exotria.createbrasswire.core.physics.DockingCouplerRegistry;
import com.exotria.createbrasswire.core.physics.DockingCouplerRegistry.DockMatch;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.TargetRef;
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
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
 * Block entity for {@link ElectromagneticDockingCouplerBlock}.
 *
 * <p>Locks face-to-face with an opposing coupler within 2.25m when both have {@code Lock = 1},
 * bridging 4 Simple + 4 {@code [Adv]} (8 total) typed {@code ANY} umbilical channels and outputting
 * {@code Docked}, {@code Partner (Target)}, {@code Alignment}, and bounded {@code [Adv] DockForce (Vec3)}.
 */
public class ElectromagneticDockingCouplerBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final int POLL_INTERVAL_TICKS = 4;

    private static final List<PortSpec> PORTS;
    static {
        List<PortSpec> list = new ArrayList<>();
        list.add(PortSpec.numberInput("Lock", 0.0));
        for (int i = 1; i <= DockingAndWinchMath.UMBILICAL_CHANNELS; i++) {
            PortSpec tx = PortSpec.anyInput("Tx_" + i);
            list.add(i > 4 ? tx.asAdvanced() : tx);
        }
        list.add(PortSpec.numberOutput("Docked"));
        list.add(PortSpec.targetOutput("Partner"));
        list.add(PortSpec.numberOutput("Alignment"));
        for (int i = 1; i <= DockingAndWinchMath.UMBILICAL_CHANNELS; i++) {
            PortSpec rx = PortSpec.anyOutput("Rx_" + i);
            list.add(i > 4 ? rx.asAdvanced() : rx);
        }
        list.add(PortSpec.vectorOutput("DockForce").asAdvanced());
        PORTS = List.copyOf(list);
    }

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();
    private final WireValue[] txChannels = DockingCouplerRegistry.emptyChannels();

    private boolean lockInput = false;
    private boolean docked = false;
    private double lastAlignment = 0.0;
    private String registeredDim = "";
    private int tickPhase = -1;
    private boolean chunkUnloaded = false;

    public ElectromagneticDockingCouplerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ELECTROMAGNETIC_DOCKING_COUPLER.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (tickPhase < 0) {
            tickPhase = Math.floorMod(worldPosition.hashCode(), POLL_INTERVAL_TICKS);
        }
        if ((sl.getGameTime() + tickPhase) % POLL_INTERVAL_TICKS != 0L) {
            return;
        }
        if (lockInput || docked || SableHelper.isInSubLevel(sl, worldPosition)) {
            syncDockState(sl);
        }
    }

    private void syncDockState(ServerLevel sl) {
        String dim = sl.dimension().location().toString();
        NodeAddr selfAddr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
        if (!registeredDim.isEmpty() && !registeredDim.equals(dim)) {
            DockingCouplerRegistry.unregister(registeredDim, selfAddr);
        }

        Direction facing = getBlockState().hasProperty(ElectromagneticDockingCouplerBlock.FACING)
                ? getBlockState().getValue(ElectromagneticDockingCouplerBlock.FACING)
                : Direction.NORTH;
        Vec3 globalPos = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition));
        Vec3 globalNorm = SableHelper.localDirToGlobal(sl, worldPosition,
                new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ())).normalize();
        Vec3d pos3 = new Vec3d(globalPos.x, globalPos.y, globalPos.z);
        Vec3d norm3 = new Vec3d(globalNorm.x, globalNorm.y, globalNorm.z);

        var sub = SableHelper.getContaining(sl, worldPosition);
        TargetRef selfTarget = sub != null
                ? TargetRef.ofSublevel(sub.getUniqueId(), dim, sub.getName() != null ? sub.getName() : "SubLevel")
                : TargetRef.ofBlock(PosUtil.toGrid(worldPosition), dim, "Docking Coupler");

        Runnable notifySelf = () -> {
            if (!isRemoved()) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(selfAddr);
            }
        };
        DockingCouplerRegistry.registerOrUpdate(
                dim, selfAddr, pos3, norm3, lockInput, selfTarget, txChannels, notifySelf);
        registeredDim = dim;

        DockMatch match = DockingCouplerRegistry.resolveDock(dim, selfAddr);
        boolean wasDocked = docked;
        docked = match.docked();
        lastAlignment = match.alignment();

        if (wasDocked != docked) {
            BlockState st = getBlockState();
            if (st.hasProperty(ElectromagneticDockingCouplerBlock.DOCKED)) {
                sl.setBlock(worldPosition, st.setValue(ElectromagneticDockingCouplerBlock.DOCKED, docked), Block.UPDATE_CLIENTS);
            }
            sl.playSound(null, worldPosition,
                    docked ? SoundEvents.ANVIL_LAND : SoundEvents.IRON_TRAPDOOR_OPEN,
                    SoundSource.BLOCKS, 0.35f, docked ? 1.45f : 0.9f);
        }

        Vec3d pdForce = docked
                ? DockingAndWinchMath.computeDockingPdForce(pos3, norm3, match.partnerPos(), Vec3d.ZERO, 0.0, sl.getGameTime())
                : Vec3d.ZERO;

        boolean changed = false;
        changed |= setOut("Docked", WireValue.ofBoolean(docked));
        changed |= setOut("Partner", WireValue.ofTarget(match.partnerTarget()));
        changed |= setOut("Alignment", WireValue.ofNumber(lastAlignment));
        for (int i = 0; i < DockingAndWinchMath.UMBILICAL_CHANNELS; i++) {
            changed |= setOut("Rx_" + (i + 1), match.rxChannels()[i]);
        }
        changed |= setOut("DockForce", WireValue.ofVector(pdForce.x(), pdForce.y(), pdForce.z()));
        if (changed) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(selfAddr, this);
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(selfAddr);
        }
    }

    private void unregisterSelf() {
        if (!registeredDim.isEmpty()) {
            DockingCouplerRegistry.unregister(registeredDim, NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            registeredDim = "";
        }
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
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
                LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
                LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        unregisterSelf();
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
        unregisterSelf();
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
                    Vec3 r = transform.applyWithoutOffsetUncentered(new Vec3(vec.x(), vec.y(), vec.z()));
                    return new Vec3d(r.x, r.y, r.z);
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
        lockInput = context.getInput("Lock").asBoolean();
        for (int i = 0; i < DockingAndWinchMath.UMBILICAL_CHANNELS; i++) {
            txChannels[i] = context.getInput("Tx_" + (i + 1));
        }
        if (level instanceof ServerLevel sl) {
            syncDockState(sl);
        }
        return false;
    }

    @Override
    public String getInspectTitle(int slot) { return "Electromagnetic Docking Coupler"; }

    @Override
    public String getExtraStatusBadge(int slot) {
        return docked ? "[DOCKED 8-Ch]" : (lockInput ? "[ARMED]" : "[Standby]");
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("Lock", lockInput);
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
        lockInput = tag.getBoolean("Lock");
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
        tooltip.add(Component.literal("    Electromagnetic Docking Coupler").withStyle(ChatFormatting.GOLD));
        if (docked) {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    DOCKED · Alignment %.0f%% (8-Ch Umbilical Active)", lastAlignment * 100.0))
                    .withStyle(ChatFormatting.GREEN));
        } else {
            tooltip.add(Component.literal(lockInput ? "    Clamp ARMED — awaiting opposing coupler" : "    Clamp Disengaged (Wire Lock = 1)")
                    .withStyle(lockInput ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        }
        return true;
    }
}
