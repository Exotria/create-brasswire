package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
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
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Creative / Admin-only {@code Hoverball} altitude-hold block entity.
 */
public class CreativeHoverballBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Enable", 1.0),
            PortSpec.numberInput("TargetY", 0.0),
            PortSpec.numberInput("HoverUp", 0.0),
            PortSpec.numberInput("HoverDown", 0.0),
            PortSpec.numberInput("Stiffness", 1.8).asAdvanced(),
            PortSpec.numberInput("Damping", 0.9).asAdvanced(),

            PortSpec.numberOutput("CurrentY"),
            PortSpec.numberOutput("HoverForceY"),
            PortSpec.numberOutput("Active")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private boolean enabled = true;
    private double targetY = Double.NaN;
    private boolean hasExplicitTargetY = false;
    private boolean hoverUp = false;
    private boolean hoverDown = false;
    private double stiffness = 1.8;
    private double damping = 0.9;
    private double lastForceY = 0.0;
    private boolean wireRegistered = false;
    private boolean chunkUnloaded = false;

    public CreativeHoverballBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CREATIVE_HOVERBALL.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!wireRegistered) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
        }
        boolean allowed = enabled
                && (!BrasswireConfig.SERVER_SPEC.isLoaded() || BrasswireConfig.SERVER.enableCreativePhysicsChips.get());
        double maxForce = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.maxCreativeForceMagnitude.get()
                : CreativePhysicsLogic.DEFAULT_MAX_FORCE;

        SableHelper.TelemetrySnapshot snap = SableHelper.sampleTelemetry(sl, worldPosition);
        double curY = snap.globalPosition().y();
        if (!Double.isFinite(targetY)) {
            targetY = curY;
        }
        if (!hasExplicitTargetY) {
            if (hoverUp) targetY += 0.25;
            if (hoverDown) targetY -= 0.25;
        }

        double forceY = allowed
                ? CreativePhysicsLogic.computeHoverForceY(curY, targetY, snap.velocityBlocksPerTick().y(), stiffness, damping, maxForce)
                : 0.0;
        lastForceY = forceY;

        boolean changed = false;
        changed |= putOut("CurrentY", WireValue.ofNumber(curY));
        changed |= putOut("HoverForceY", WireValue.ofNumber(forceY));
        changed |= putOut("Active", WireValue.ofNumber(allowed ? 1.0 : 0.0));
        if (changed) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
        }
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
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
        }
    }
    @Override public void onChunkUnloaded() {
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
    @Override public void setRemoved() {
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
        enabled = ctx.getInput("Enable").asBoolean();
        hasExplicitTargetY = inputConnections.containsKey("TargetY") || constantOverrides.containsKey("TargetY");
        if (hasExplicitTargetY) {
            targetY = ctx.getInput("TargetY").asNumber();
        }
        hoverUp = ctx.getInput("HoverUp").asBoolean();
        hoverDown = ctx.getInput("HoverDown").asBoolean();
        stiffness = ctx.getInput("Stiffness").asNumber();
        damping = ctx.getInput("Damping").asNumber();
        return false;
    }
    @Override public String getInspectTitle(int slot) { return "Creative Hoverball"; }
    @Override public String getExtraStatusBadge(int slot) { return String.format(Locale.ROOT, "[Fy=%.1f]", lastForceY); }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        if (Double.isFinite(targetY)) tag.putDouble("TargetY", targetY);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        targetY = tag.contains("TargetY") ? tag.getDouble("TargetY") : Double.NaN;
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
