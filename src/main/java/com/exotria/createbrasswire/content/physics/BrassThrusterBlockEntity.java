package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath;
import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath.FuelProfile;
import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath.ThrusterStep;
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
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Block entity for {@code Survival Linear Thruster} and {@code Survival Vector Thruster}.
 *
 * <p>Holds a {@value ThrusterAndGyroMath#THRUSTER_TANK_CAPACITY_MB} mB fluid fuel tank exposed via
 * NeoForge {@code Capabilities.FluidHandler.BLOCK}, burns fuel proportionally to thrust, emits
 * plume particles, and outputs {@code FuelRatio}, {@code BurnRate}, {@code Thrusting}, and
 * {@code ThrustVec (Vec3)}.
 */
public class BrassThrusterBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> LINEAR_PORTS = List.of(
            PortSpec.numberInput("Throttle", 0.0),

            PortSpec.numberOutput("FuelRatio"),
            PortSpec.numberOutput("BurnRate"),
            PortSpec.numberOutput("Thrusting"),
            PortSpec.vectorOutput("ThrustVec").asAdvanced()
    );

    private static final List<PortSpec> VECTOR_PORTS = List.of(
            PortSpec.vectorInput("ForceVec"),
            PortSpec.numberInput("Throttle", 0.0).asAdvanced(),

            PortSpec.numberOutput("FuelRatio"),
            PortSpec.numberOutput("BurnRate"),
            PortSpec.numberOutput("Thrusting"),
            PortSpec.vectorOutput("ThrustVec").asAdvanced()
    );

    private final boolean vectorCapable;
    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private final FluidTank fuelTank = new FluidTank(ThrusterAndGyroMath.THRUSTER_TANK_CAPACITY_MB, stack -> {
        String id = BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString();
        return ThrusterAndGyroMath.resolveFuelProfile(id).thrustMultiplier() > 0.0;
    }) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };

    private double throttleInput = 0.0;
    private Vec3d forceVecInput = Vec3d.ZERO;
    private double fractionalBurnAccum = 0.0;
    private boolean thrusting = false;
    private double lastBurnRate = 0.0;
    private Vec3d lastThrustVec = Vec3d.ZERO;
    private boolean chunkUnloaded = false;

    public BrassThrusterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, boolean vectorCapable) {
        super(type, pos, state);
        this.vectorCapable = vectorCapable;
    }

    public static BrassThrusterBlockEntity createLinear(BlockPos pos, BlockState state) {
        return new BrassThrusterBlockEntity(ModBlockEntities.BRASS_LINEAR_THRUSTER.get(), pos, state, false);
    }

    public static BrassThrusterBlockEntity createVector(BlockPos pos, BlockState state) {
        return new BrassThrusterBlockEntity(ModBlockEntities.BRASS_VECTOR_THRUSTER.get(), pos, state, true);
    }

    public IFluidHandler getFluidHandler() {
        return fuelTank;
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        Direction facing = getBlockState().hasProperty(BrassThrusterBlock.FACING)
                ? getBlockState().getValue(BrassThrusterBlock.FACING)
                : Direction.SOUTH;
        Vec3d mountAxis = new Vec3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());

        Vec3d commandVec;
        if (vectorCapable && (inputConnections.containsKey("ForceVec") || constantOverrides.containsKey("ForceVec"))) {
            commandVec = ThrusterAndGyroMath.clampToGimbalCone(forceVecInput, mountAxis);
        } else {
            double t = ThrusterAndGyroMath.clampThrottle(throttleInput);
            commandVec = new Vec3d(mountAxis.x() * t, mountAxis.y() * t, mountAxis.z() * t);
        }

        FluidStack fluid = fuelTank.getFluid();
        String fluidId = fluid.isEmpty() ? "" : BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString();
        FuelProfile profile = ThrusterAndGyroMath.resolveFuelProfile(fluidId);

        ThrusterStep step = ThrusterAndGyroMath.stepThruster(commandVec, profile, fluid.getAmount());
        if (step.thrusting()) {
            fractionalBurnAccum += step.burnMbThisTick();
            int drainMb = (int) Math.floor(fractionalBurnAccum);
            if (drainMb > 0) {
                fuelTank.drain(drainMb, IFluidHandler.FluidAction.EXECUTE);
                fractionalBurnAccum -= drainMb;
            }
            // Spawn crisp exhaust plume particles every 2 ticks
            if ((sl.getGameTime() & 1L) == 0L) {
                double px = worldPosition.getX() + 0.5 - mountAxis.x() * 0.65;
                double py = worldPosition.getY() + 0.5 - mountAxis.y() * 0.65;
                double pz = worldPosition.getZ() + 0.5 - mountAxis.z() * 0.65;
                sl.sendParticles(
                        profile.hydroJet() ? ParticleTypes.BUBBLE_POP : ParticleTypes.FLAME,
                        px, py, pz, 1,
                        -step.thrustVector().x() * 0.12,
                        -step.thrustVector().y() * 0.12,
                        -step.thrustVector().z() * 0.12,
                        0.04
                );
            }
        }

        boolean wasThrusting = thrusting;
        thrusting = step.thrusting();
        lastBurnRate = step.burnRateMbPerSec();
        lastThrustVec = step.thrustVector();

        if (wasThrusting != thrusting && getBlockState().hasProperty(BrassThrusterBlock.THRUSTING)) {
            sl.setBlock(worldPosition, getBlockState().setValue(BrassThrusterBlock.THRUSTING, thrusting), Block.UPDATE_CLIENTS);
        }

        double fuelRatio = (double) fuelTank.getFluidAmount() / ThrusterAndGyroMath.THRUSTER_TANK_CAPACITY_MB;
        boolean changed = false;
        changed |= setOut("FuelRatio", WireValue.ofNumber(fuelRatio));
        changed |= setOut("BurnRate", WireValue.ofNumber(lastBurnRate));
        changed |= setOut("Thrusting", WireValue.ofBoolean(thrusting));
        changed |= setOut("ThrustVec", WireValue.ofVector(lastThrustVec.x(), lastThrustVec.y(), lastThrustVec.z()));
        if (changed) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(addr);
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
    public List<PortSpec> getPorts() { return vectorCapable ? VECTOR_PORTS : LINEAR_PORTS; }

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
        throttleInput = ThrusterAndGyroMath.clampThrottle(context.getInput("Throttle").asNumber());
        if (vectorCapable) {
            forceVecInput = context.getInput("ForceVec").asVector();
        }
        return false;
    }

    @Override
    public String getInspectTitle(int slot) {
        return vectorCapable ? "Survival Vector Thruster" : "Survival Linear Thruster";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        return thrusting ? "[FIRING]" : String.format(Locale.ROOT, "[%d mB]", fuelTank.getFluidAmount());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CompoundTag tankTag = new CompoundTag();
        fuelTank.writeToNBT(registries, tankTag);
        tag.put("FuelTank", tankTag);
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
        if (tag.contains("FuelTank", Tag.TAG_COMPOUND)) {
            fuelTank.readFromNBT(registries, tag.getCompound("FuelTank"));
        }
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
        tooltip.add(Component.literal("    " + getInspectTitle(0)).withStyle(ChatFormatting.GOLD));
        FluidStack f = fuelTank.getFluid();
        String fuelName = f.isEmpty() ? "Empty" : f.getHoverName().getString();
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                        "    Fuel: %s (%d / %d mB)", fuelName, f.getAmount(), ThrusterAndGyroMath.THRUSTER_TANK_CAPACITY_MB))
                .withStyle(f.isEmpty() ? ChatFormatting.RED : ChatFormatting.AQUA));
        if (thrusting) {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    FIRING · Burn %.1f mB/s", lastBurnRate))
                    .withStyle(ChatFormatting.YELLOW));
        }
        return true;
    }
}
