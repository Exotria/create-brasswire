package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.physics.CreativePhysicsLogic;
import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath;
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
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Creative / Admin-only fuel-free Linear / Vector Thruster block entity (server-clamped).
 */
public class CreativeThrusterBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity {

    private static final List<PortSpec> LINEAR_PORTS = List.of(
            PortSpec.numberInput("Throttle", 0.0),
            PortSpec.numberInput("ForceScale", 20.0).asAdvanced(),

            PortSpec.numberOutput("Thrusting"),
            PortSpec.vectorOutput("ThrustVec")
    );

    private static final List<PortSpec> VECTOR_PORTS = List.of(
            PortSpec.vectorInput("ForceVec"),
            PortSpec.numberInput("Throttle", 0.0).asAdvanced(),

            PortSpec.numberOutput("Thrusting"),
            PortSpec.vectorOutput("ThrustVec")
    );

    private final boolean vectorCapable;
    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private double throttle = 0.0;
    private double forceScale = 20.0;
    private Vec3d forceVec = Vec3d.ZERO;
    private Vec3d activeThrust = Vec3d.ZERO;
    private boolean thrusting = false;
    private boolean wireRegistered = false;
    private boolean chunkUnloaded = false;

    public CreativeThrusterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, boolean vectorCapable) {
        super(type, pos, state);
        this.vectorCapable = vectorCapable;
    }

    public static CreativeThrusterBlockEntity createLinear(BlockPos pos, BlockState state) {
        return new CreativeThrusterBlockEntity(ModBlockEntities.CREATIVE_LINEAR_THRUSTER.get(), pos, state, false);
    }

    public static CreativeThrusterBlockEntity createVector(BlockPos pos, BlockState state) {
        return new CreativeThrusterBlockEntity(ModBlockEntities.CREATIVE_VECTOR_THRUSTER.get(), pos, state, true);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (!wireRegistered) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
        }
        boolean allowed = !BrasswireConfig.SERVER_SPEC.isLoaded() || BrasswireConfig.SERVER.enableCreativePhysicsChips.get();
        double maxForce = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.maxCreativeForceMagnitude.get()
                : CreativePhysicsLogic.DEFAULT_MAX_FORCE;

        Direction facing = getBlockState().hasProperty(CreativeThrusterBlock.FACING)
                ? getBlockState().getValue(CreativeThrusterBlock.FACING)
                : Direction.SOUTH;
        Vec3d axis = new Vec3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());

        Vec3d desired;
        if (!allowed) {
            desired = Vec3d.ZERO;
        } else if (vectorCapable && (inputConnections.containsKey("ForceVec") || constantOverrides.containsKey("ForceVec"))) {
            desired = CreativePhysicsLogic.clampVector(forceVec, maxForce);
        } else {
            double t = ThrusterAndGyroMath.clampThrottle(throttle);
            double mag = Math.max(0.0, Math.min(maxForce, Math.abs(forceScale)));
            desired = CreativePhysicsLogic.clampVector(new Vec3d(axis.x() * t * mag, axis.y() * t * mag, axis.z() * t * mag), maxForce);
        }

        boolean nowThrusting = desired.lengthSquared() > 1e-6;
        if (nowThrusting && (sl.getGameTime() & 1L) == 0L) {
            sl.sendParticles(
                    ParticleTypes.WITCH,
                    worldPosition.getX() + 0.5 - axis.x() * 0.65,
                    worldPosition.getY() + 0.5 - axis.y() * 0.65,
                    worldPosition.getZ() + 0.5 - axis.z() * 0.65,
                    1, 0.05, 0.05, 0.05, 0.02
            );
        }

        if (nowThrusting != thrusting && getBlockState().hasProperty(CreativeThrusterBlock.THRUSTING)) {
            sl.setBlock(worldPosition, getBlockState().setValue(CreativeThrusterBlock.THRUSTING, nowThrusting), Block.UPDATE_ALL);
        }
        thrusting = nowThrusting;
        activeThrust = desired;

        boolean changed = false;
        changed |= putOut("Thrusting", WireValue.ofNumber(thrusting ? 1.0 : 0.0));
        changed |= putOut("ThrustVec", WireValue.ofVector(activeThrust));
        if (changed) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
        }
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level == null) return;
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
        } else if (level instanceof ServerLevel sl) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                wireRegistered = false;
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
                wireRegistered = false;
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

    @Override public List<PortSpec> getPorts() { return vectorCapable ? VECTOR_PORTS : LINEAR_PORTS; }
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
        if (c == null) { inputConnections.remove(id); cachedInputs.remove(id); }
        else { inputConnections.put(id, c); }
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
        throttle = ThrusterAndGyroMath.clampThrottle(ctx.getInput("Throttle").asNumber());
        if (vectorCapable) {
            forceVec = ctx.getInput("ForceVec").asVector();
        } else {
            forceScale = ctx.getInput("ForceScale").asNumber();
        }
        return false;
    }
    @Override public String getInspectTitle(int slot) { return vectorCapable ? "Creative Vector Thruster" : "Creative Linear Thruster"; }
    @Override public String getExtraStatusBadge(int slot) { return thrusting ? String.format(Locale.ROOT, "[F=%.1f]", Math.sqrt(activeThrust.lengthSquared())) : "[CREATIVE]"; }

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
