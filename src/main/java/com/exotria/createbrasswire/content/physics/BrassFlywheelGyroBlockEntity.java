package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath;
import com.exotria.createbrasswire.core.physics.ThrusterAndGyroMath.GyroStep;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
 * Create-driven {@code Brass Flywheel Gyro / Reaction Wheel} block entity.
 *
 * <p>Spins up angular momentum from Create shaft RPM and expends it on wired {@code TorqueVec (Vec3)}
 * or {@code StabilizeStrength (0..1)}, reporting {@code StoredMomentum (0..1)}, {@code Saturated (0/1)},
 * {@code AppliedTorque (Vec3)}, and {@code FlywheelRpm}.
 */
public class BrassFlywheelGyroBlockEntity extends KineticBlockEntity
        implements IWireNode, TransformableBlockEntity {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.vectorInput("TorqueVec"),
            PortSpec.numberInput("StabilizeStrength", 0.0),

            PortSpec.numberOutput("StoredMomentum"),
            PortSpec.numberOutput("Saturated"),
            PortSpec.vectorOutput("AppliedTorque").asAdvanced(),
            PortSpec.numberOutput("FlywheelRpm").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private Vec3d torqueCmd = Vec3d.ZERO;
    private double stabilizeStrength = 0.0;
    private double storedMomentum = 0.0;
    private boolean saturated = false;
    private Vec3d appliedTorque = Vec3d.ZERO;
    private boolean wireRegistered = false;

    public BrassFlywheelGyroBlockEntity(BlockPos pos, BlockState state) {
        this(com.exotria.createbrasswire.registry.ModBlockEntities.BRASS_FLYWHEEL_GYRO.get(), pos, state);
    }

    public BrassFlywheelGyroBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public float calculateStressApplied() {
        return 2.0f; // Lightweight onboard Create SU load
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (!wireRegistered) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            wireRegistered = true;
        }

        GyroStep step = ThrusterAndGyroMath.stepFlywheelGyro(
                storedMomentum, getSpeed(), isOverStressed(), torqueCmd, stabilizeStrength);
        storedMomentum = step.nextMomentum();
        saturated = step.saturated();
        appliedTorque = step.appliedTorque();

        boolean changed = false;
        changed |= setOut("StoredMomentum", WireValue.ofNumber(step.normalizedMomentum()));
        changed |= setOut("Saturated", WireValue.ofBoolean(saturated));
        changed |= setOut("AppliedTorque", WireValue.ofVector(appliedTorque.x(), appliedTorque.y(), appliedTorque.z()));
        changed |= setOut("FlywheelRpm", WireValue.ofNumber(Math.abs(getSpeed())));
        if (changed) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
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

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
        }
    }

    @Override
    public void onChunkUnloaded() {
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
    public void remove() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
        }
        super.remove();
    }

    @Override
    public void invalidate() {
        if (level != null && level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
        }
        super.invalidate();
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) return;
        OffsetTransformUtil.transformConnectionMap(
                inputConnections,
                offset -> PosUtil.toGrid(transform.applyWithoutOffset(PosUtil.toBlock(offset))),
                vec -> {
                    Vec3 r = transform.applyWithoutOffsetUncentered(new Vec3(vec.x(), vec.y(), vec.z()));
                    return new Vec3d(r.x, r.y, r.z);
                }
        );
        setChanged();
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
        sendData();
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        WireConnection rem = inputConnections.remove(inputPortId);
        cachedInputs.remove(inputPortId);
        if (rem != null) {
            setChanged();
            sendData();
            return true;
        }
        return false;
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        if (inputConnections.remove(inputPortId) != null) {
            cachedInputs.remove(inputPortId);
            setChanged();
            sendData();
        }
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        torqueCmd = context.getInput("TorqueVec").asVector();
        double s = context.getInput("StabilizeStrength").asNumber();
        stabilizeStrength = Double.isFinite(s) ? Math.max(0.0, Math.min(1.0, s)) : 0.0;
        return false;
    }

    @Override
    public String getInspectTitle(int slot) { return "Brass Flywheel Gyro"; }

    @Override
    public String getExtraStatusBadge(int slot) {
        if (saturated) return "[SATURATED]";
        return String.format(Locale.ROOT, "[%.0f%% Spin]", storedMomentum);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean base = super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        tooltip.add(Component.literal("    Brass Flywheel Gyro").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                        "    Stored Momentum: %.0f%% | Shaft: %.0f RPM", storedMomentum, Math.abs(getSpeed())))
                .withStyle(saturated ? ChatFormatting.RED : ChatFormatting.AQUA));
        if (saturated) {
            tooltip.add(Component.literal("    SATURATED — spin up Create shaft to recharge!")
                    .withStyle(ChatFormatting.GOLD));
        }
        return base || true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putDouble("Mom", storedMomentum);
        tag.putBoolean("Sat", saturated);
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        if (!clientPacket) {
            if (!constantOverrides.isEmpty()) {
                tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
            }
            if (!cachedInputs.isEmpty()) {
                tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
            }
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        storedMomentum = Math.max(0.0, Math.min(ThrusterAndGyroMath.GYRO_MAX_MOMENTUM, tag.getDouble("Mom")));
        saturated = tag.getBoolean("Sat");
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        if (!clientPacket) {
            constantOverrides.clear();
            cachedInputs.clear();
            AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
            AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
            wireRegistered = false;
        }
    }
}
