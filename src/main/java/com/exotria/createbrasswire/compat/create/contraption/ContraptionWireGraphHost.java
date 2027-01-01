package com.exotria.createbrasswire.compat.create.contraption;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.graph.WireGraphHost;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Ephemeral per-{@link Contraption} {@link WireGraphHost} evaluating Brasswire circuits in
 * contraption-local space with single-tick ownership and per-contraption budget isolation.
 *
 * <p>Stored in a {@link WeakHashMap} keyed by {@link Contraption} so disassembled or unloaded
 * contraptions are garbage-collected automatically with zero memory leaks.
 */
public final class ContraptionWireGraphHost implements WireGraphHost {

    private static final AtomicLong NEXT_SCOPE_ID = new AtomicLong(1L);
    private static final Map<Contraption, ContraptionWireGraphHost> INSTANCES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class ActorRecord {
        MovementContext context;
        final Map<Integer, ContraptionWireNode> slots = new HashMap<>();
        OrientationMath.EulerAngles lastOrientation = null;
        long lastOrientationTick = Long.MIN_VALUE;
    }

    private final long scopeId;
    private final WireGraphEngine engine;
    private final Map<BlockPos, ActorRecord> actors = new HashMap<>();
    private final Map<NodeAddr, ContraptionWireNode> nodeLookup = new HashMap<>();

    private long currentTick = 0L;
    private long lastEvaluatedTick = Long.MIN_VALUE;

    private ContraptionWireGraphHost() {
        this.scopeId = NEXT_SCOPE_ID.getAndIncrement();
        this.engine = new WireGraphEngine(this, BrasswireConfig::snapshotGraphConfig);
    }

    public static ContraptionWireGraphHost get(Contraption contraption) {
        return INSTANCES.computeIfAbsent(contraption, ignored -> new ContraptionWireGraphHost());
    }

    public static ContraptionWireGraphHost getIfPresent(Contraption contraption) {
        return contraption == null ? null : INSTANCES.get(contraption);
    }

    public WireGraphEngine engine() {
        return engine;
    }

    public void attachActor(MovementContext ctx) {
        if (ctx == null || ctx.world == null || ctx.world.isClientSide || ctx.localPos == null) {
            return;
        }
        ActorRecord existing = actors.get(ctx.localPos);
        if (existing != null) {
            existing.context = ctx;
            return;
        }
        ActorRecord rec = new ActorRecord();
        rec.context = ctx;
        HolderLookup.Provider registries = ctx.world.registryAccess();
        List<ContraptionWireNode> parsed = ContraptionWireNode.fromActorNbt(
                ctx.localPos,
                ctx.state,
                ctx.blockEntityData,
                registries
        );
        BlockPos initialWorldPos = ctx.position != null
                ? BlockPos.containing(SableHelper.projectToGlobal(ctx.world, ctx.position))
                : BlockPos.ZERO;

        for (ContraptionWireNode node : parsed) {
            node.setHostLevel(ctx.world);
            rec.slots.put(node.addr().slot(), node);
            nodeLookup.put(node.addr(), node);
            engine.registerNode(node.addr(), node);
            engine.scheduleDirty(node.addr());

            if (node.kind() == ContraptionWireNode.NodeKind.REDSTONE_LINK) {
                NodeAddr addr = node.addr();
                node.attachRedstoneLink(ctx.world, initialWorldPos, () -> engine.notifyOutputsChanged(addr));
            }
        }
        actors.put(ctx.localPos.immutable(), rec);
    }

    /**
     * Called on each server actor tick. Updates per-actor live state (button timers, wireless link
     * position, vehicle sensor telemetry) and executes {@link WireGraphEngine#tick()} strictly
     * once per contraption per game tick.
     */
    public void onActorTick(MovementContext ctx) {
        if (ctx == null || ctx.world == null || ctx.world.isClientSide || ctx.localPos == null) {
            return;
        }
        attachActor(ctx);
        ActorRecord rec = actors.get(ctx.localPos);
        if (rec == null) {
            return;
        }
        rec.context = ctx;

        long gameTime = ctx.world.getGameTime();
        currentTick = gameTime;

        // Per-actor live updates
        for (ContraptionWireNode node : rec.slots.values()) {
            node.setHostLevel(ctx.world);
            switch (node.kind()) {
                case BUTTON -> {
                    if (node.tickButtonTimer()) {
                        engine.notifyOutputsChanged(node.addr());
                    }
                }
                case REDSTONE_LINK -> node.updateRedstoneLinkLocation(ctx.world, ctx.position);
                case VEHICLE_SENSOR -> sampleContraptionSensor(ctx, rec, node, gameTime);
                default -> {}
            }
        }

        // Single-tick ownership: evaluate contraption graph at most once per game tick
        if (lastEvaluatedTick != gameTime) {
            lastEvaluatedTick = gameTime;
            engine.tick();
            flushDirtyActors();
        }
    }

    private void sampleContraptionSensor(
            MovementContext ctx,
            ActorRecord rec,
            ContraptionWireNode node,
            long gameTime
    ) {
        Vec3 rawPos = ctx.position != null ? ctx.position : Vec3.ZERO;
        Vec3 globalPos = SableHelper.projectToGlobal(ctx.world, rawPos);
        Vec3 motion = ctx.motion != null ? ctx.motion : Vec3.ZERO;

        OrientationMath.EulerAngles angles = OrientationMath.EulerAngles.ZERO;
        AbstractContraptionEntity entity = ctx.contraption != null ? ctx.contraption.entity : null;
        if (entity != null) {
            Vec3 r = entity.applyRotation(new Vec3(1, 0, 0), 1.0f);
            Vec3 u = entity.applyRotation(new Vec3(0, 1, 0), 1.0f);
            Vec3 f = entity.applyRotation(new Vec3(0, 0, 1), 1.0f);
            angles = OrientationMath.fromBasis(
                    new Vec3d(r.x, r.y, r.z),
                    new Vec3d(u.x, u.y, u.z),
                    new Vec3d(f.x, f.y, f.z)
            );
        }

        Vec3d angVel = Vec3d.ZERO;
        if (rec.lastOrientation != null && gameTime > rec.lastOrientationTick) {
            double dtTicks = gameTime - rec.lastOrientationTick;
            double scale = 20.0 / dtTicks;
            double dPitch = shortestDeltaDeg(rec.lastOrientation.pitchDeg(), angles.pitchDeg()) * scale;
            double dYaw = shortestDeltaDeg(rec.lastOrientation.yawDeg(), angles.yawDeg()) * scale;
            double dRoll = shortestDeltaDeg(rec.lastOrientation.rollDeg(), angles.rollDeg()) * scale;
            angVel = new Vec3d(dPitch, dYaw, dRoll);
        }
        rec.lastOrientation = angles;
        rec.lastOrientationTick = gameTime;

        if (node.updateContraptionTelemetry(
                new Vec3d(globalPos.x, globalPos.y, globalPos.z),
                new Vec3d(motion.x, motion.y, motion.z),
                angles,
                angVel
        )) {
            engine.notifyOutputsChanged(node.addr());
        }
    }

    private static double shortestDeltaDeg(double from, double to) {
        double d = (to - from) % 360.0;
        if (d > 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    /**
     * Flushes all live slot state of {@code ctx}'s actor back into {@code ctx.blockEntityData}.
     */
    public void flushActor(MovementContext ctx) {
        if (ctx == null || ctx.localPos == null) {
            return;
        }
        ActorRecord rec = actors.get(ctx.localPos);
        if (rec != null) {
            writeRecordToNbt(rec, ctx.blockEntityData);
        }
    }

    /**
     * Flushes NBT and unregisters the actor (and any moving wireless Redstone Links) on disassembly.
     */
    public void detachActor(MovementContext ctx) {
        if (ctx == null || ctx.localPos == null) {
            return;
        }
        ActorRecord rec = actors.remove(ctx.localPos);
        if (rec == null) {
            return;
        }
        writeRecordToNbt(rec, ctx.blockEntityData);
        for (ContraptionWireNode node : rec.slots.values()) {
            node.detachRedstoneLink(ctx.world);
            nodeLookup.remove(node.addr());
            engine.unregisterNode(node.addr());
        }
    }

    /**
     * Handles live player interaction on a moving button chip at {@code localPos}.
     *
     * @return status text for player action bar, or {@code null} if no button exists at {@code localPos}.
     */
    public String interactButtonAt(BlockPos localPos, int preferredSlot, boolean sneakToggleMode) {
        ActorRecord rec = actors.get(localPos);
        if (rec == null) {
            return null;
        }
        ContraptionWireNode target = null;
        if (preferredSlot >= 0) {
            ContraptionWireNode candidate = rec.slots.get(preferredSlot);
            if (candidate != null && candidate.kind() == ContraptionWireNode.NodeKind.BUTTON) {
                target = candidate;
            }
        }
        if (target == null) {
            for (ContraptionWireNode n : rec.slots.values()) {
                if (n.kind() == ContraptionWireNode.NodeKind.BUTTON) {
                    target = n;
                    break;
                }
            }
        }
        if (target == null) {
            return null;
        }

        String feedback;
        if (sneakToggleMode) {
            boolean toggle = target.toggleButtonMode();
            engine.notifyOutputsChanged(target.addr());
            feedback = toggle ? "Button Mode: Toggle" : "Button Mode: Momentary";
        } else {
            target.pressButton();
            engine.notifyOutputsChanged(target.addr());
            feedback = target.isButtonActive() ? "Button: ON" : "Button: OFF";
        }
        if (rec.context != null) {
            writeRecordToNbt(rec, rec.context.blockEntityData);
        }
        return feedback;
    }

    public CompoundTag getActorNbt(BlockPos localPos) {
        ActorRecord rec = actors.get(localPos);
        return rec != null && rec.context != null ? rec.context.blockEntityData : null;
    }

    private void flushDirtyActors() {
        for (ActorRecord rec : actors.values()) {
            if (rec.context == null || rec.context.blockEntityData == null) {
                continue;
            }
            boolean anyDirty = false;
            for (ContraptionWireNode node : rec.slots.values()) {
                if (node.isDirtyNbt()) {
                    anyDirty = true;
                    break;
                }
            }
            if (anyDirty) {
                writeRecordToNbt(rec, rec.context.blockEntityData);
            }
        }
    }

    private static void writeRecordToNbt(ActorRecord rec, CompoundTag actorTag) {
        if (actorTag == null || rec.slots.isEmpty()) {
            return;
        }
        boolean multi = rec.slots.values().iterator().next().isMultiSlotBacked();
        if (!multi) {
            ContraptionWireNode single = rec.slots.get(0);
            if (single != null) {
                single.writeBackToTag(actorTag);
            }
            return;
        }
        if (!actorTag.contains("Slots", Tag.TAG_LIST)) {
            return;
        }
        ListTag list = actorTag.getList("Slots", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag st = list.getCompound(i);
            int slot = st.getInt("Slot");
            ContraptionWireNode node = rec.slots.get(slot);
            if (node != null) {
                node.writeBackToTag(st);
            }
        }
    }

    // ---- WireGraphHost ----

    @Override
    public long getCurrentTick() {
        return currentTick;
    }

    @Override
    public boolean isPositionLoaded(GridPos pos) {
        return actors.containsKey(PosUtil.toBlock(pos));
    }

    @Override
    public WireNode getNode(NodeAddr addr) {
        return nodeLookup.get(addr);
    }

    @Override
    public long getScopeKey(GridPos pos) {
        return scopeId;
    }

    @Override
    public void markNodeChanged(NodeAddr addr) {
        // Dirty NBT flags are flushed after engine.tick() in onActorTick
    }

    @Override
    public void pruneConnection(NodeAddr receiverAddr, String inputPortId) {
        ContraptionWireNode node = nodeLookup.get(receiverAddr);
        if (node != null) {
            node.removeConnectionInternal(inputPortId);
        }
    }
}
