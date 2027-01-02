package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.physics.DockingAndWinchMath;
import com.exotria.createbrasswire.core.physics.DockingAndWinchMath.WinchStepResult;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Block entity for {@link WiredBrassWinchBlock} ({@code wired_brass_winch}).
 *
 * <p>Supports standard taut cable reeling ({@code TargetLength}, {@code ReelSpeed}, {@code Attach},
 * {@code Release}) and {@code [Adv] Spring / Elastic} Hooke's-law mode ({@code ElasticMode},
 * {@code Stiffness}, {@code Damping}). Syncs live cable endpoint coordinates to
 * {@code WiredBrassWinchRenderer} only while attached.
 */
public class WiredBrassWinchBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("TargetLength", DockingAndWinchMath.WINCH_DEFAULT_LENGTH),
            PortSpec.numberInput("ReelSpeed", DockingAndWinchMath.WINCH_DEFAULT_REEL_SPEED),
            PortSpec.numberInput("Attach", 0.0),
            PortSpec.numberInput("Release", 0.0),
            PortSpec.numberInput("ElasticMode", 0.0).asAdvanced(),
            PortSpec.numberInput("Stiffness", DockingAndWinchMath.WINCH_DEFAULT_STIFFNESS).asAdvanced(),
            PortSpec.numberInput("Damping", DockingAndWinchMath.WINCH_DEFAULT_DAMPING).asAdvanced(),

            PortSpec.numberOutput("CurrentLength"),
            PortSpec.numberOutput("Tension"),
            PortSpec.numberOutput("Attached"),
            PortSpec.targetOutput("LoadTarget"),
            PortSpec.vectorOutput("CableEndPos").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    // Wired inputs
    private double targetLength = DockingAndWinchMath.WINCH_DEFAULT_LENGTH;
    private double reelSpeed = DockingAndWinchMath.WINCH_DEFAULT_REEL_SPEED;
    private boolean elasticMode = false;
    private double stiffness = DockingAndWinchMath.WINCH_DEFAULT_STIFFNESS;
    private double damping = DockingAndWinchMath.WINCH_DEFAULT_DAMPING;
    private boolean prevAttach = false;
    private boolean prevRelease = false;

    // Tether state
    @Nullable
    private UUID attachedEntityId = null;
    private String attachedEntityName = "";
    private double currentLength = DockingAndWinchMath.WINCH_DEFAULT_LENGTH;
    private double lastTension = 0.0;
    private Vec3d syncedEndOffset = Vec3d.ZERO;
    private boolean chunkUnloaded = false;

    public WiredBrassWinchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRED_BRASS_WINCH.get(), pos, state);
    }

    public boolean isAttached() { return attachedEntityId != null; }
    public double getCurrentLength() { return currentLength; }
    public double getLastTension() { return lastTension; }
    public boolean isElasticMode() { return elasticMode; }
    public Vec3d getSyncedEndOffset() { return syncedEndOffset; }

    public void toggleManualAttach(Player player) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (attachedEntityId != null) {
            detach(sl);
            player.displayClientMessage(Component.translatable("message.create_brasswire.winch_released"), true);
        } else {
            if (tryAttachNearest(sl, player)) {
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.winch_attached", attachedEntityName), true);
            } else {
                player.displayClientMessage(Component.translatable("message.create_brasswire.winch_no_target"), true);
            }
        }
    }

    private boolean tryAttachNearest(ServerLevel sl, @Nullable Player excludePlayer) {
        Direction dir = getBlockState().hasProperty(WiredBrassWinchBlock.FACING)
                ? getBlockState().getValue(WiredBrassWinchBlock.FACING)
                : Direction.DOWN;
        Vec3 anchor = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition));
        Vec3 probeCenter = anchor.add(dir.getStepX() * 2.5, dir.getStepY() * 2.5, dir.getStepZ() * 2.5);
        AABB box = new AABB(probeCenter, probeCenter).inflate(3.5);
        List<Entity> candidates = sl.getEntitiesOfClass(Entity.class, box,
                e -> e.isAlive() && !e.isRemoved() && !e.isSpectator()
                        && e != excludePlayer
                        && (e instanceof AbstractMinecart || e instanceof LivingEntity));
        if (candidates.isEmpty()) {
            return false;
        }
        Entity best = candidates.get(0);
        double bestD = best.position().distanceToSqr(anchor);
        for (int i = 1; i < candidates.size(); i++) {
            double d = candidates.get(i).position().distanceToSqr(anchor);
            if (d < bestD) {
                best = candidates.get(i);
                bestD = d;
            }
        }
        attachedEntityId = best.getUUID();
        attachedEntityName = best.getName().getString();
        currentLength = DockingAndWinchMath.clampWinchLength(Math.sqrt(bestD));
        updateBlockAttachedState(sl, true);
        sl.playSound(null, worldPosition, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 0.55f, 1.15f);
        setChanged();
        syncClient();
        return true;
    }

    private void detach(ServerLevel sl) {
        if (attachedEntityId == null) {
            return;
        }
        attachedEntityId = null;
        attachedEntityName = "";
        lastTension = 0.0;
        syncedEndOffset = Vec3d.ZERO;
        updateBlockAttachedState(sl, false);
        sl.playSound(null, worldPosition, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 0.45f, 1.1f);
        pushOutputs(sl, TargetRef.EMPTY, Vec3d.ZERO);
        setChanged();
        syncClient();
    }

    private void updateBlockAttachedState(ServerLevel sl, boolean attached) {
        BlockState st = getBlockState();
        if (st.hasProperty(WiredBrassWinchBlock.ATTACHED) && st.getValue(WiredBrassWinchBlock.ATTACHED) != attached) {
            sl.setBlock(worldPosition, st.setValue(WiredBrassWinchBlock.ATTACHED, attached), Block.UPDATE_CLIENTS);
        }
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || attachedEntityId == null) {
            return;
        }
        Entity load = sl.getEntity(attachedEntityId);
        if (load == null || !load.isAlive() || load.isRemoved()) {
            detach(sl);
            return;
        }

        Vec3 anchor = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition));
        Vec3 loadPos = load.position().add(0.0, load.getBbHeight() * 0.5, 0.0);
        if (anchor.distanceToSqr(loadPos) > (DockingAndWinchMath.WINCH_MAX_LENGTH + 8.0) * (DockingAndWinchMath.WINCH_MAX_LENGTH + 8.0)) {
            detach(sl); // Safety snap if teleported way beyond max cable length
            return;
        }

        Vec3 vel = load.getDeltaMovement();
        WinchStepResult res = DockingAndWinchMath.stepWinch(
                new Vec3d(anchor.x, anchor.y, anchor.z),
                new Vec3d(loadPos.x, loadPos.y, loadPos.z),
                new Vec3d(vel.x, vel.y, vel.z),
                currentLength,
                targetLength,
                reelSpeed,
                elasticMode,
                stiffness,
                damping
        );

        currentLength = res.nextLength();
        lastTension = res.tension();
        if (res.impulse().x() != 0.0 || res.impulse().y() != 0.0 || res.impulse().z() != 0.0) {
            load.push(res.impulse().x(), res.impulse().y(), res.impulse().z());
            load.resetFallDistance();
            load.hurtMarked = true;
        }

        Vec3d endWorld = new Vec3d(loadPos.x, loadPos.y, loadPos.z);
        Vec3d newRelOffset = new Vec3d(loadPos.x - anchor.x, loadPos.y - anchor.y, loadPos.z - anchor.z);
        boolean offsetMoved = Math.abs(newRelOffset.x() - syncedEndOffset.x()) >= 0.05
                || Math.abs(newRelOffset.y() - syncedEndOffset.y()) >= 0.05
                || Math.abs(newRelOffset.z() - syncedEndOffset.z()) >= 0.05;
        if (offsetMoved) {
            syncedEndOffset = newRelOffset;
            syncClient();
        }

        TargetRef ref = TargetRef.ofEntity(load.getUUID(), sl.dimension().location().toString(), load.getName().getString());
        pushOutputs(sl, ref, endWorld);
    }

    private void pushOutputs(ServerLevel sl, TargetRef targetRef, Vec3d endWorld) {
        boolean changed = false;
        changed |= setOut("CurrentLength", WireValue.ofNumber(currentLength));
        changed |= setOut("Tension", WireValue.ofNumber(lastTension));
        changed |= setOut("Attached", WireValue.ofBoolean(attachedEntityId != null));
        changed |= setOut("LoadTarget", WireValue.ofTarget(targetRef));
        changed |= setOut("CableEndPos", WireValue.ofVector(endWorld.x(), endWorld.y(), endWorld.z()));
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
        targetLength = DockingAndWinchMath.clampWinchLength(context.getInput("TargetLength").asNumber());
        reelSpeed = DockingAndWinchMath.clampReelSpeed(context.getInput("ReelSpeed").asNumber());
        elasticMode = context.getInput("ElasticMode").asBoolean();
        stiffness = DockingAndWinchMath.clampStiffness(context.getInput("Stiffness").asNumber());
        damping = DockingAndWinchMath.clampDamping(context.getInput("Damping").asNumber());

        boolean attachHigh = context.getInput("Attach").asBoolean();
        boolean releaseHigh = context.getInput("Release").asBoolean();
        boolean risingAttach = attachHigh && !prevAttach;
        boolean risingRelease = releaseHigh && !prevRelease;
        prevAttach = attachHigh;
        prevRelease = releaseHigh;

        if (level instanceof ServerLevel sl) {
            if (risingRelease && attachedEntityId != null) {
                detach(sl);
            } else if (risingAttach && attachedEntityId == null) {
                tryAttachNearest(sl, null);
            }
        }
        return false;
    }

    @Override
    public String getInspectTitle(int slot) {
        return elasticMode ? "Wired Brass Winch [Spring]" : "Wired Brass Winch";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        return attachedEntityId != null
                ? String.format(Locale.ROOT, "[%.1fm]", currentLength)
                : "[Free]";
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("CurLen", currentLength);
        tag.putDouble("TgtLen", targetLength);
        tag.putBoolean("Elastic", elasticMode);
        if (attachedEntityId != null) {
            tag.putUUID("LoadUuid", attachedEntityId);
            tag.putString("LoadName", attachedEntityName);
        }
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
        currentLength = tag.contains("CurLen")
                ? DockingAndWinchMath.clampWinchLength(tag.getDouble("CurLen"))
                : DockingAndWinchMath.WINCH_DEFAULT_LENGTH;
        targetLength = tag.contains("TgtLen")
                ? DockingAndWinchMath.clampWinchLength(tag.getDouble("TgtLen"))
                : DockingAndWinchMath.WINCH_DEFAULT_LENGTH;
        elasticMode = tag.getBoolean("Elastic");
        attachedEntityId = tag.hasUUID("LoadUuid") ? tag.getUUID("LoadUuid") : null;
        attachedEntityName = tag.getString("LoadName");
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
        tag.putBoolean("Attached", attachedEntityId != null);
        tag.putBoolean("Elastic", elasticMode);
        tag.putDouble("Tension", lastTension);
        tag.putDouble("EndX", syncedEndOffset.x());
        tag.putDouble("EndY", syncedEndOffset.y());
        tag.putDouble("EndZ", syncedEndOffset.z());
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        boolean att = tag.getBoolean("Attached");
        if (!att) {
            attachedEntityId = null;
        } else if (attachedEntityId == null) {
            attachedEntityId = new UUID(0L, 1L); // Client render sentinel
        }
        elasticMode = tag.getBoolean("Elastic");
        lastTension = tag.getDouble("Tension");
        syncedEndOffset = new Vec3d(tag.getDouble("EndX"), tag.getDouble("EndY"), tag.getDouble("EndZ"));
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
        tooltip.add(Component.literal("    Wired Brass Winch ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(elasticMode ? "[ELASTIC SPRING]" : "[CABLE]")
                        .withStyle(elasticMode ? ChatFormatting.AQUA : ChatFormatting.GRAY)));
        if (attachedEntityId != null) {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Load: %s | Len: %.1fm | Tension: %.0f%%",
                            attachedEntityName.isEmpty() ? "Attached" : attachedEntityName,
                            currentLength, lastTension * 100.0))
                    .withStyle(ChatFormatting.GREEN));
        } else {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Unattached (Target: %.1fm — Right-click to hook nearby load)", targetLength))
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }
}
