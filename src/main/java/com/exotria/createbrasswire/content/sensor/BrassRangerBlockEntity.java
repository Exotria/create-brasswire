package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.RangerGimbalMath;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Block entity for {@code Ranger + Laser 2.0} ({@link BrassRangerBlock}).
 *
 * <p>Performs a staggered 5 Hz optical raycast (up to 128 blocks) against both blocks/fluids and
 * visible entities (respecting Spectator & Invisibility), outputting {@code Distance}, {@code Hit},
 * {@code HitPos}, {@code HitNormal}, {@code HitTarget}, and {@code HitBlock}, plus syncing
 * quantized Laser 2.0 beam telemetry to clients for {@code BrassRangerRenderer}.
 */
public class BrassRangerBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final int POLL_INTERVAL_TICKS = 4; // 5 Hz staggered

    public static final List<PortSpec> RANGER_PORTS = List.of(
            PortSpec.numberInput("MaxRange", RangerGimbalMath.DEFAULT_RANGE),
            PortSpec.numberInput("LaserOn", 1.0),
            PortSpec.numberInput("LaserColor", 0.0),
            PortSpec.numberInput("DetectEntities", 1.0).asAdvanced(),
            PortSpec.numberInput("DetectFluids", 0.0).asAdvanced(),

            PortSpec.numberOutput("Distance"),
            PortSpec.numberOutput("Hit"),
            PortSpec.vectorOutput("HitPos"),
            PortSpec.vectorOutput("HitNormal"),
            PortSpec.targetOutput("HitTarget"),
            PortSpec.stringOutput("HitBlock")
    );

    /** Shared optical raycast helper reused by both standalone {@code BrassRanger} and socketed {@code BrassGimbalAimer}. */
    public record RaycastSample(
            boolean hit,
            double distance,
            Vec3 hitPos,
            Vec3 hitNormal,
            TargetRef hitTarget,
            String hitBlockId
    ) {}

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private double maxRange = RangerGimbalMath.DEFAULT_RANGE;
    private boolean laserOn = true;
    private int laserColorIndex = 0;
    private boolean detectEntities = true;
    private boolean detectFluids = false;

    // Synced render telemetry
    private double beamLength = RangerGimbalMath.DEFAULT_RANGE;
    private boolean lastHit = false;
    private String lastHitSummary = "";
    private double lastSyncedLength = -1.0;
    private int lastSyncedColor = -1;
    private boolean lastSyncedLaserOn = true;
    private int tickPhase = -1;
    private boolean chunkUnloaded = false;

    public BrassRangerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_RANGER.get(), pos, state);
    }

    public boolean isLaserOn() { return laserOn; }
    public int getLaserColorRgb() { return RangerGimbalMath.laserRgbForIndex(laserColorIndex); }
    public double getBeamLength() { return beamLength; }
    public boolean isLastHit() { return lastHit; }
    public double getMaxRange() { return maxRange; }

    /**
     * Executes a combined block/fluid + entity raycast along {@code globalDir} from {@code start}
     * up to {@code maxRange} blocks.
     */
    public static RaycastSample performRaycast(
            ServerLevel sl,
            Vec3 start,
            Vec3 globalDir,
            double maxRange,
            boolean detectEntities,
            boolean detectFluids
    ) {
        Vec3 dir = globalDir.normalize();
        Vec3 end = start.add(dir.scale(maxRange));

        BlockHitResult blockHit = sl.clip(new ClipContext(
                start, end,
                ClipContext.Block.COLLIDER,
                detectFluids ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE,
                CollisionContext.empty()
        ));

        boolean hitBlock = blockHit.getType() == HitResult.Type.BLOCK;
        double bestDistSq = hitBlock ? start.distanceToSqr(blockHit.getLocation()) : maxRange * maxRange;
        Vec3 clampedEnd = hitBlock ? blockHit.getLocation() : end;

        EntityHitResult entityHit = null;
        if (detectEntities) {
            AABB sweep = new AABB(start, clampedEnd).inflate(0.5);
            entityHit = ProjectileUtil.getEntityHitResult(
                    sl, null, start, clampedEnd, sweep,
                    e -> e.isAlive() && !e.isRemoved() && !e.isSpectator()
                            && !(e instanceof Player p && p.isInvisible())
            );
        }

        String dimId = sl.dimension().location().toString();
        if (entityHit != null) {
            double entDistSq = start.distanceToSqr(entityHit.getLocation());
            if (entDistSq <= bestDistSq) {
                Entity e = entityHit.getEntity();
                Vec3 hp = entityHit.getLocation();
                Vec3 normal = dir.scale(-1.0);
                TargetRef ref = TargetRef.ofEntity(e.getUUID(), dimId, e.getName().getString());
                return new RaycastSample(true, Math.sqrt(entDistSq), hp, normal, ref, "");
            }
        }

        if (hitBlock) {
            Vec3 hp = blockHit.getLocation();
            Direction face = blockHit.getDirection();
            Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
            String blockId = BuiltInRegistries.BLOCK.getKey(sl.getBlockState(blockHit.getBlockPos()).getBlock()).toString();
            TargetRef ref = TargetRef.ofBlock(PosUtil.toGrid(blockHit.getBlockPos()), dimId, blockId);
            return new RaycastSample(true, Math.sqrt(bestDistSq), hp, normal, ref, blockId);
        }

        return new RaycastSample(false, maxRange, end, Vec3.ZERO, TargetRef.EMPTY, "");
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
        runRaycastAndPush(sl);
    }

    private void runRaycastAndPush(ServerLevel sl) {
        Direction facing = getBlockState().hasProperty(BrassRangerBlock.FACING)
                ? getBlockState().getValue(BrassRangerBlock.FACING)
                : Direction.NORTH;
        Vec3 localDir = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Vec3 globalDir = SableHelper.localDirToGlobal(sl, worldPosition, localDir).normalize();
        Vec3 origin = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition));
        Vec3 start = origin.add(globalDir.scale(0.52));

        RaycastSample sample = performRaycast(sl, start, globalDir, maxRange, detectEntities, detectFluids);
        beamLength = sample.distance();
        lastHit = sample.hit();
        lastHitSummary = sample.hit()
                ? (!sample.hitBlockId().isEmpty() ? sample.hitBlockId() : sample.hitTarget().label())
                : "";

        boolean changed = false;
        changed |= setOut("Distance", WireValue.ofNumber(sample.distance()));
        changed |= setOut("Hit", WireValue.ofBoolean(sample.hit()));
        changed |= setOut("HitPos", WireValue.ofVector(sample.hitPos().x, sample.hitPos().y, sample.hitPos().z));
        changed |= setOut("HitNormal", WireValue.ofVector(sample.hitNormal().x, sample.hitNormal().y, sample.hitNormal().z));
        changed |= setOut("HitTarget", WireValue.ofTarget(sample.hitTarget()));
        changed |= setOut("HitBlock", WireValue.ofString(sample.hitBlockId()));
        if (changed) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(addr);
        }

        // Quantized laser sync (0.05m deadband so static beams send 0 packets)
        if (laserOn != lastSyncedLaserOn
                || laserColorIndex != lastSyncedColor
                || Math.abs(beamLength - lastSyncedLength) >= 0.05) {
            lastSyncedLaserOn = laserOn;
            lastSyncedColor = laserColorIndex;
            lastSyncedLength = beamLength;
            syncClient();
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
    public List<PortSpec> getPorts() { return RANGER_PORTS; }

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
        maxRange = RangerGimbalMath.clampRange(context.getInput("MaxRange").asNumber());
        boolean nextLaser = context.getInput("LaserOn").asBoolean();
        laserColorIndex = RangerGimbalMath.clampLaserColorIndex(context.getInput("LaserColor").asNumber());
        detectEntities = context.getInput("DetectEntities").asBoolean();
        detectFluids = context.getInput("DetectFluids").asBoolean();

        if (nextLaser != laserOn) {
            laserOn = nextLaser;
            if (level instanceof ServerLevel sl && getBlockState().hasProperty(BrassRangerBlock.LASER_ACTIVE)) {
                sl.setBlock(worldPosition, getBlockState().setValue(BrassRangerBlock.LASER_ACTIVE, laserOn), Block.UPDATE_CLIENTS);
            }
        }
        if (level instanceof ServerLevel sl) {
            runRaycastAndPush(sl);
        }
        return false;
    }

    @Override
    public String getInspectTitle(int slot) { return "Ranger + Laser 2.0"; }

    @Override
    public String getExtraStatusBadge(int slot) {
        return lastHit ? String.format(Locale.ROOT, "[%.1fm]", beamLength) : "[Clear]";
    }

    // ---- NBT Persistence & Client Sync ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("MaxRange", maxRange);
        tag.putBoolean("LaserOn", laserOn);
        tag.putInt("LaserCol", laserColorIndex);
        tag.putBoolean("DetEnt", detectEntities);
        tag.putBoolean("DetFld", detectFluids);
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
        maxRange = tag.contains("MaxRange")
                ? RangerGimbalMath.clampRange(tag.getDouble("MaxRange"))
                : RangerGimbalMath.DEFAULT_RANGE;
        laserOn = !tag.contains("LaserOn") || tag.getBoolean("LaserOn");
        laserColorIndex = RangerGimbalMath.clampLaserColorIndex(tag.getInt("LaserCol"));
        detectEntities = !tag.contains("DetEnt") || tag.getBoolean("DetEnt");
        detectFluids = tag.getBoolean("DetFld");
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
        tag.putBoolean("LaserOn", laserOn);
        tag.putInt("LaserCol", laserColorIndex);
        tag.putDouble("BeamLen", beamLength);
        tag.putBoolean("Hit", lastHit);
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        laserOn = !tag.contains("LaserOn") || tag.getBoolean("LaserOn");
        laserColorIndex = RangerGimbalMath.clampLaserColorIndex(tag.getInt("LaserCol"));
        beamLength = tag.contains("BeamLen") ? Math.max(0.0, tag.getDouble("BeamLen")) : RangerGimbalMath.DEFAULT_RANGE;
        lastHit = tag.getBoolean("Hit");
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
        tooltip.add(Component.literal("    Ranger + Laser 2.0").withStyle(ChatFormatting.GOLD));
        if (lastHit) {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Lock: %.2fm (%s)", beamLength, lastHitSummary))
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Clear (Max %.0fm | Laser %s)", maxRange, laserOn ? "ON" : "OFF"))
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }
}
