package com.exotria.createbrasswire.content.physics;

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
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Creative / Admin-only {@code Wired Admin Portal} block entity (0 idle TPS; event-driven step or rising-edge Trigger).
 */
public class WirePortalBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity {

    private static final long TELEPORT_COOLDOWN_TICKS = 20L;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Enable", 0.0),
            PortSpec.vectorInput("DestPos"),
            PortSpec.numberInput("Trigger", 0.0).asAdvanced(),
            PortSpec.targetInput("Target").asAdvanced(),

            PortSpec.numberOutput("Active"),
            PortSpec.numberOutput("LastDistance"),
            PortSpec.numberOutput("Fault"),
            PortSpec.stringOutput("FaultReason")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();
    private final Map<UUID, Long> cooldownByEntity = new HashMap<>();

    private boolean enabled = false;
    private Vec3d destPos = Vec3d.ZERO;
    private boolean lastTriggerHigh = false;
    private double lastDistance = 0.0;
    private boolean fault = false;
    private String faultReason = "";
    private boolean chunkUnloaded = false;

    public WirePortalBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_PORTAL.get(), pos, state);
    }

    public void onEntityStep(Entity entity) {
        if (!enabled || entity == null || !(level instanceof ServerLevel sl)) {
            return;
        }
        teleportEntity(sl, entity);
    }

    private void teleportEntity(ServerLevel sl, Entity entity) {
        long now = sl.getGameTime();
        Long until = cooldownByEntity.get(entity.getUUID());
        if (until != null && now < until) {
            return;
        }
        boolean allow = !BrasswireConfig.SERVER_SPEC.isLoaded() || BrasswireConfig.SERVER.enableWirePortal.get();
        double maxDist = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.wirePortalMaxDistance.get()
                : CreativePhysicsLogic.DEFAULT_PORTAL_MAX_DIST;
        Vec3d origin = new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5);

        CreativePhysicsLogic.PortalCheck check = CreativePhysicsLogic.validatePortalDestination(origin, destPos, allow, maxDist);
        if (!check.allowed()) {
            fault = true;
            faultReason = check.faultReason();
            pushOutputs(sl);
            return;
        }

        cooldownByEntity.put(entity.getUUID(), now + TELEPORT_COOLDOWN_TICKS);
        if (cooldownByEntity.size() > 64) {
            cooldownByEntity.entrySet().removeIf(e -> now >= e.getValue());
        }

        entity.teleportTo(destPos.x(), destPos.y(), destPos.z());
        entity.resetFallDistance();
        sl.playSound(null, worldPosition, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 0.7f, 1.1f);
        sl.sendParticles(ParticleTypes.PORTAL, destPos.x(), destPos.y() + 0.8, destPos.z(), 16, 0.35, 0.5, 0.35, 0.08);
        lastDistance = check.distance();
        fault = false;
        faultReason = "";
        pushOutputs(sl);
    }

    private void pushOutputs(ServerLevel sl) {
        if (updateOutputs()) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
        }
    }

    private boolean updateOutputs() {
        boolean changed = false;
        changed |= putOut("Active", WireValue.ofNumber(enabled ? 1.0 : 0.0));
        changed |= putOut("LastDistance", WireValue.ofNumber(lastDistance));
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
        destPos = ctx.getInput("DestPos").asVector();
        boolean trig = ctx.getInput("Trigger").asBoolean();
        boolean rising = trig && !lastTriggerHigh;
        lastTriggerHigh = trig;

        if (rising && enabled && level instanceof ServerLevel sl) {
            TargetRef targetRef = ctx.getInput("Target").asTarget();
            if (targetRef.isValid() && targetRef.uuid() != null) {
                Entity ent = sl.getEntity(targetRef.uuid());
                if (ent != null && ent.isAlive()) {
                    teleportEntity(sl, ent);
                }
            }
        }
        return updateOutputs();
    }
    @Override public String getInspectTitle(int slot) { return "Wired Admin Portal"; }
    @Override public String getExtraStatusBadge(int slot) { return fault ? "[FAULT:" + faultReason + "]" : (enabled ? "[ARMED]" : "[OFF]"); }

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
