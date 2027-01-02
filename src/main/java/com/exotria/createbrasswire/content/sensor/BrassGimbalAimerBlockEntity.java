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
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.sensor.RangerGimbalMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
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
import net.minecraft.world.item.ItemStack;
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
 * Block entity for {@link BrassGimbalAimerBlock} ({@code brass_gimbal_aimer}).
 *
 * <p>Deliberately takes mount-local {@code Yaw}, {@code Pitch}, {@code [Adv] Roll} (or 1-wire
 * {@code [Adv] AnglesIn (Vec3)}) and {@code [Adv] Offset (Vec3)} while outputting live
 * {@code WorldOrigin}, {@code MountAngles}, {@code CurrentAngles}, and {@code OnTarget}—acting
 * as Brasswire's hands-on Quaternion & Frame-Transform teaching anchor ({@code world_to_local},
 * {@code quat_compose}, {@code quat_angle_delta}, {@code quat_slerp}). When a {@code Ranger + Laser 2.0}
 * is socketed in its wrist, exposes all Ranger ports right on its static baseplate.
 */
public class BrassGimbalAimerBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final int RANGER_POLL_INTERVAL_TICKS = 4;

    public enum PayloadKind {
        NONE("none", "Empty"),
        RANGER("ranger", "Ranger + Laser 2.0");

        private final String id;
        private final String displayName;

        PayloadKind(String id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        public String id() { return id; }
        public String displayName() { return displayName; }

        public static PayloadKind byId(String raw) {
            if (raw != null) {
                for (PayloadKind k : values()) {
                    if (k.id.equalsIgnoreCase(raw)) {
                        return k;
                    }
                }
            }
            return NONE;
        }
    }

    private static final List<PortSpec> BASE_PORTS = List.of(
            PortSpec.numberInput("Yaw", 0.0),
            PortSpec.numberInput("Pitch", 0.0),
            PortSpec.numberInput("Roll", 0.0).asAdvanced(),
            PortSpec.vectorInput("AnglesIn").asAdvanced(),
            PortSpec.vectorInput("Offset").asAdvanced(),

            PortSpec.vectorOutput("WorldOrigin"),
            PortSpec.vectorOutput("MountAngles"),
            PortSpec.vectorOutput("CurrentAngles"),
            PortSpec.numberOutput("OnTarget"),
            PortSpec.numberOutput("HasPayload")
    );

    private static final List<PortSpec> RANGER_COMBINED_PORTS;
    static {
        List<PortSpec> combined = new ArrayList<>(BASE_PORTS.size() + BrassRangerBlockEntity.RANGER_PORTS.size());
        combined.addAll(BASE_PORTS);
        combined.addAll(BrassRangerBlockEntity.RANGER_PORTS);
        RANGER_COMBINED_PORTS = List.copyOf(combined);
    }

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    // Gimbal state
    private PayloadKind payload = PayloadKind.NONE;
    private double targetYaw = 0.0;
    private double targetPitch = 0.0;
    private double targetRoll = 0.0;
    private double currentYaw = 0.0;
    private double currentPitch = 0.0;
    private double currentRoll = 0.0;
    private Vec3d offsetLocal = Vec3d.ZERO;

    // Socketed Ranger state
    private double maxRange = RangerGimbalMath.DEFAULT_RANGE;
    private boolean laserOn = true;
    private int laserColorIndex = 0;
    private boolean detectEntities = true;
    private boolean detectFluids = false;
    private double beamLength = RangerGimbalMath.DEFAULT_RANGE;
    private boolean lastHit = false;

    private double lastSyncedYaw = Double.NaN;
    private double lastSyncedPitch = Double.NaN;
    private double lastSyncedBeam = -1.0;
    private Vec3d lastSyncedOffset = Vec3d.ZERO;
    private int tickPhase = -1;
    private boolean chunkUnloaded = false;

    public BrassGimbalAimerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_GIMBAL_AIMER.get(), pos, state);
    }

    public static boolean isCompatiblePayload(ItemStack stack) {
        return stack != null && stack.is(ModItems.BRASS_RANGER.get());
    }

    public boolean hasPayload() { return payload != PayloadKind.NONE; }
    public PayloadKind getPayload() { return payload; }
    public String getPayloadDisplayName() { return payload.displayName(); }
    public double getCurrentYaw() { return currentYaw; }
    public double getCurrentPitch() { return currentPitch; }
    public double getCurrentRoll() { return currentRoll; }
    public Vec3d getOffsetLocal() { return offsetLocal; }
    public boolean isLaserOn() { return payload == PayloadKind.RANGER && laserOn; }
    public int getLaserColorRgb() { return RangerGimbalMath.laserRgbForIndex(laserColorIndex); }
    public double getBeamLength() { return beamLength; }
    public boolean isLastHit() { return lastHit; }

    public ItemStack createPayloadItemStack() {
        return payload == PayloadKind.RANGER
                ? new ItemStack(ModItems.BRASS_RANGER.get())
                : ItemStack.EMPTY;
    }

    public ItemStack socketPayload(ItemStack stack) {
        ItemStack previous = createPayloadItemStack();
        if (stack.is(ModItems.BRASS_RANGER.get())) {
            payload = PayloadKind.RANGER;
        }
        onPayloadSchemaChanged();
        return previous;
    }

    public ItemStack ejectPayload() {
        ItemStack previous = createPayloadItemStack();
        if (payload != PayloadKind.NONE) {
            payload = PayloadKind.NONE;
            onPayloadSchemaChanged();
        }
        return previous;
    }

    private void onPayloadSchemaChanged() {
        if (level != null) {
            level.invalidateCapabilities(worldPosition);
        }
        setChanged();
        syncClient();
        if (level instanceof ServerLevel sl) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
        }
    }

    /** Returns mount-local orthonormal basis {@code [forward, right, up]} for the open mounting face. */
    public static Vec3d[] mountBasis(Direction openFace) {
        return switch (openFace) {
            case UP -> new Vec3d[]{new Vec3d(0, 0, -1), new Vec3d(1, 0, 0), new Vec3d(0, 1, 0)};
            case DOWN -> new Vec3d[]{new Vec3d(0, 0, -1), new Vec3d(-1, 0, 0), new Vec3d(0, -1, 0)};
            case NORTH -> new Vec3d[]{new Vec3d(0, 0, -1), new Vec3d(1, 0, 0), new Vec3d(0, 1, 0)};
            case SOUTH -> new Vec3d[]{new Vec3d(0, 0, 1), new Vec3d(-1, 0, 0), new Vec3d(0, 1, 0)};
            case EAST -> new Vec3d[]{new Vec3d(1, 0, 0), new Vec3d(0, 0, 1), new Vec3d(0, 1, 0)};
            case WEST -> new Vec3d[]{new Vec3d(-1, 0, 0), new Vec3d(0, 0, -1), new Vec3d(0, 1, 0)};
        };
    }

    public Direction getOpenFace() {
        return getBlockState().hasProperty(BrassGimbalAimerBlock.FACING)
                ? getBlockState().getValue(BrassGimbalAimerBlock.FACING)
                : Direction.UP;
    }

    /** Computes the mount-local unit aim vector of the articulated head. */
    public Vec3d computeLocalAimDir() {
        Vec3d[] basis = mountBasis(getOpenFace());
        return RangerGimbalMath.aimDirectionFromMountAngles(basis[0], basis[1], basis[2], currentPitch, currentYaw);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (tickPhase < 0) {
            tickPhase = Math.floorMod(worldPosition.hashCode(), RANGER_POLL_INTERVAL_TICKS);
        }

        // Smooth mechanical slew toward target angles
        double nextYaw = RangerGimbalMath.slewAngleDeg(currentYaw, targetYaw, RangerGimbalMath.DEFAULT_SLEW_DEG_PER_TICK);
        double nextPitch = RangerGimbalMath.slewPitchDeg(currentPitch, targetPitch, RangerGimbalMath.DEFAULT_SLEW_DEG_PER_TICK);
        double nextRoll = RangerGimbalMath.slewAngleDeg(currentRoll, targetRoll, RangerGimbalMath.DEFAULT_SLEW_DEG_PER_TICK);
        boolean slewed = Math.abs(nextYaw - currentYaw) > 1e-4
                || Math.abs(nextPitch - currentPitch) > 1e-4
                || Math.abs(nextRoll - currentRoll) > 1e-4;
        currentYaw = nextYaw;
        currentPitch = nextPitch;
        currentRoll = nextRoll;

        boolean pollTick = ((sl.getGameTime() + tickPhase) % RANGER_POLL_INTERVAL_TICKS) == 0L;
        if (!slewed && !pollTick) {
            return;
        }

        boolean changed = refreshBaseTelemetry(sl);
        if (payload == PayloadKind.RANGER && pollTick) {
            changed |= runSocketedRanger(sl);
        }
        if (changed) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(addr);
        }

        if (Double.isNaN(lastSyncedYaw)
                || Math.abs(currentYaw - lastSyncedYaw) >= 0.4
                || Math.abs(currentPitch - lastSyncedPitch) >= 0.4
                || Math.abs(beamLength - lastSyncedBeam) >= 0.05
                || !Objects.equals(offsetLocal, lastSyncedOffset)) {
            lastSyncedYaw = currentYaw;
            lastSyncedPitch = currentPitch;
            lastSyncedBeam = beamLength;
            lastSyncedOffset = offsetLocal;
            syncClient();
        }
    }

    private boolean refreshBaseTelemetry(ServerLevel sl) {
        Vec3 headLocal = new Vec3(
                worldPosition.getX() + 0.5 + offsetLocal.x(),
                worldPosition.getY() + 0.5 + offsetLocal.y(),
                worldPosition.getZ() + 0.5 + offsetLocal.z()
        );
        Vec3 worldOrigin = SableHelper.projectToGlobal(sl, headLocal);

        // Combine mount face attitude with host Sable sublevel attitude (MountAngles)
        SableHelper.TelemetrySnapshot tele = SableHelper.sampleTelemetry(sl, worldPosition);
        OrientationMath.EulerAngles mountEuler = tele != null ? tele.orientation() : OrientationMath.EulerAngles.ZERO;
        boolean onTarget = RangerGimbalMath.isOnTarget(
                currentPitch, targetPitch, currentYaw, targetYaw, currentRoll, targetRoll);

        boolean changed = false;
        changed |= setOut("WorldOrigin", WireValue.ofVector(worldOrigin.x, worldOrigin.y, worldOrigin.z));
        changed |= setOut("MountAngles", WireValue.ofVector(mountEuler.pitchDeg(), mountEuler.yawDeg(), mountEuler.rollDeg()));
        changed |= setOut("CurrentAngles", WireValue.ofVector(currentPitch, currentYaw, currentRoll));
        changed |= setOut("OnTarget", WireValue.ofBoolean(onTarget));
        changed |= setOut("HasPayload", WireValue.ofBoolean(hasPayload()));
        return changed;
    }

    private boolean runSocketedRanger(ServerLevel sl) {
        Vec3d localDir = computeLocalAimDir();
        Vec3 globalDir = SableHelper.localDirToGlobal(sl, worldPosition,
                new Vec3(localDir.x(), localDir.y(), localDir.z())).normalize();
        Vec3 headLocal = new Vec3(
                worldPosition.getX() + 0.5 + offsetLocal.x(),
                worldPosition.getY() + 0.5 + offsetLocal.y(),
                worldPosition.getZ() + 0.5 + offsetLocal.z()
        );
        Vec3 origin = SableHelper.projectToGlobal(sl, headLocal);
        Vec3 start = origin.add(globalDir.scale(0.32));

        BrassRangerBlockEntity.RaycastSample sample = BrassRangerBlockEntity.performRaycast(
                sl, start, globalDir, maxRange, detectEntities, detectFluids);
        beamLength = sample.distance();
        lastHit = sample.hit();

        boolean changed = false;
        changed |= setOut("Distance", WireValue.ofNumber(sample.distance()));
        changed |= setOut("Hit", WireValue.ofBoolean(sample.hit()));
        changed |= setOut("HitPos", WireValue.ofVector(sample.hitPos().x, sample.hitPos().y, sample.hitPos().z));
        changed |= setOut("HitNormal", WireValue.ofVector(sample.hitNormal().x, sample.hitNormal().y, sample.hitNormal().z));
        changed |= setOut("HitTarget", WireValue.ofTarget(sample.hitTarget()));
        changed |= setOut("HitBlock", WireValue.ofString(sample.hitBlockId()));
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
    public List<PortSpec> getPorts() {
        return payload == PayloadKind.RANGER ? RANGER_COMBINED_PORTS : BASE_PORTS;
    }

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
        if (inputConnections.containsKey("AnglesIn") || constantOverrides.containsKey("AnglesIn")) {
            Vec3d ang = context.getInput("AnglesIn").asVector();
            targetPitch = RangerGimbalMath.clampPitchDeg(ang.x());
            targetYaw = RangerGimbalMath.clampYawDeg(ang.y());
            targetRoll = RangerGimbalMath.clampRollDeg(ang.z());
        } else {
            targetYaw = RangerGimbalMath.clampYawDeg(context.getInput("Yaw").asNumber());
            targetPitch = RangerGimbalMath.clampPitchDeg(context.getInput("Pitch").asNumber());
            targetRoll = RangerGimbalMath.clampRollDeg(context.getInput("Roll").asNumber());
        }
        Direction open = getOpenFace();
        offsetLocal = RangerGimbalMath.clampGimbalOffset(
                context.getInput("Offset").asVector(),
                new Vec3d(open.getStepX(), open.getStepY(), open.getStepZ())
        );

        if (payload == PayloadKind.RANGER) {
            maxRange = RangerGimbalMath.clampRange(context.getInput("MaxRange").asNumber());
            laserOn = context.getInput("LaserOn").asBoolean();
            laserColorIndex = RangerGimbalMath.clampLaserColorIndex(context.getInput("LaserColor").asNumber());
            detectEntities = context.getInput("DetectEntities").asBoolean();
            detectFluids = context.getInput("DetectFluids").asBoolean();
        }
        return false;
    }

    @Override
    public String getInspectTitle(int slot) {
        return hasPayload() ? "Brass Gimbal [" + payload.displayName() + "]" : "Brass Gimbal Aimer";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        return String.format(Locale.ROOT, "[Y:%.0f° P:%.0f°]", currentYaw, currentPitch);
    }

    // ---- Persistence & Sync ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Payload", payload.id());
        tag.putDouble("CurYaw", currentYaw);
        tag.putDouble("CurPitch", currentPitch);
        tag.putDouble("CurRoll", currentRoll);
        tag.putDouble("OffX", offsetLocal.x());
        tag.putDouble("OffY", offsetLocal.y());
        tag.putDouble("OffZ", offsetLocal.z());
        tag.putBoolean("LaserOn", laserOn);
        tag.putInt("LaserCol", laserColorIndex);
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
        payload = PayloadKind.byId(tag.getString("Payload"));
        currentYaw = RangerGimbalMath.clampYawDeg(tag.getDouble("CurYaw"));
        currentPitch = RangerGimbalMath.clampPitchDeg(tag.getDouble("CurPitch"));
        currentRoll = RangerGimbalMath.clampRollDeg(tag.getDouble("CurRoll"));
        targetYaw = currentYaw;
        targetPitch = currentPitch;
        targetRoll = currentRoll;
        offsetLocal = new Vec3d(tag.getDouble("OffX"), tag.getDouble("OffY"), tag.getDouble("OffZ"));
        laserOn = !tag.contains("LaserOn") || tag.getBoolean("LaserOn");
        laserColorIndex = RangerGimbalMath.clampLaserColorIndex(tag.getInt("LaserCol"));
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
        tag.putString("Payload", payload.id());
        tag.putDouble("CurYaw", currentYaw);
        tag.putDouble("CurPitch", currentPitch);
        tag.putDouble("CurRoll", currentRoll);
        tag.putDouble("OffX", offsetLocal.x());
        tag.putDouble("OffY", offsetLocal.y());
        tag.putDouble("OffZ", offsetLocal.z());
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
        payload = PayloadKind.byId(tag.getString("Payload"));
        currentYaw = RangerGimbalMath.clampYawDeg(tag.getDouble("CurYaw"));
        currentPitch = RangerGimbalMath.clampPitchDeg(tag.getDouble("CurPitch"));
        currentRoll = RangerGimbalMath.clampRollDeg(tag.getDouble("CurRoll"));
        offsetLocal = new Vec3d(tag.getDouble("OffX"), tag.getDouble("OffY"), tag.getDouble("OffZ"));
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
        tooltip.add(Component.literal("    Brass Gimbal Aimer").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Socket: " + payload.displayName())
                .withStyle(hasPayload() ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                        "    Angles (Mount-Local): Yaw %.1f° · Pitch %.1f°", currentYaw, currentPitch))
                .withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.literal("    Tip: Pair w/ Quaternion Chips (world_to_local, quat_angle_delta)")
                .withStyle(ChatFormatting.DARK_GRAY));
        return true;
    }
}
