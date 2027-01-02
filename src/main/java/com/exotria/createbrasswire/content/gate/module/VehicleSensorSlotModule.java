package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.create.contraption.ContraptionWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 panel module delivering Sable sublevel and moving Create contraption telemetry
 * ({@code InSubLevel}, {@code Position}, {@code Velocity}, {@code Speed}, {@code Pitch},
 * {@code Yaw}, {@code Roll}, {@code Heading}, {@code AngVel}).
 */
public final class VehicleSensorSlotModule implements ChipSlotModule {

    private boolean blocksPerSecond = true;
    private boolean activeSubLevel = false;

    public boolean isBlocksPerSecond() {
        return blocksPerSecond;
    }

    public boolean isActiveSubLevel() {
        return activeSubLevel;
    }

    public void configure(ChipModuleHost host, int slotIndex, boolean bps, String newLabel) {
        this.blocksPerSecond = bps;
        host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(newLabel));
        Level level = host.hostLevel();
        if (!host.isContraptionHost() && level != null && !level.isClientSide) {
            applySnapshot(host, slotIndex, SableHelper.sampleTelemetry(level, host.hostPos()));
        }
        host.syncClientsImmediate();
    }

    public boolean applySnapshot(ChipModuleHost host, int slotIndex, SableHelper.TelemetrySnapshot snap) {
        if (snap == null) {
            return false;
        }
        return applyTelemetry(
                host,
                slotIndex,
                snap.inSubLevel(),
                snap.globalPosition(),
                snap.velocityBlocksPerTick(),
                snap.orientation(),
                snap.angularVelocityDegPerSec(),
                snap.localVelocityBlocksPerTick(),
                snap.subLevelTarget()
        );
    }

    /** Backwards-compatible overload for moving Create contraptions (derives LocalVelocity from Euler). */
    public boolean applyTelemetry(
            ChipModuleHost host,
            int slotIndex,
            boolean inSubLevel,
            Vec3d globalPos,
            Vec3d velocityBlocksPerTick,
            OrientationMath.EulerAngles orientation,
            Vec3d angularVelDegPerSec
    ) {
        return applyTelemetry(
                host,
                slotIndex,
                inSubLevel,
                globalPos,
                velocityBlocksPerTick,
                orientation,
                angularVelDegPerSec,
                OrientationMath.worldVectorToLocal(orientation, velocityBlocksPerTick),
                com.exotria.createbrasswire.core.value.TargetRef.EMPTY
        );
    }

    /** Shared telemetry writer used by both Sable world polling and moving Create contraptions. */
    public boolean applyTelemetry(
            ChipModuleHost host,
            int slotIndex,
            boolean inSubLevel,
            Vec3d globalPos,
            Vec3d velocityBlocksPerTick,
            OrientationMath.EulerAngles orientation,
            Vec3d angularVelDegPerSec,
            Vec3d localVelocityBlocksPerTick,
            com.exotria.createbrasswire.core.value.TargetRef subLevelTarget
    ) {
        double unitScale = blocksPerSecond ? 20.0 : 1.0;
        Vec3d scaledVel = new Vec3d(
                velocityBlocksPerTick.x() * unitScale,
                velocityBlocksPerTick.y() * unitScale,
                velocityBlocksPerTick.z() * unitScale
        );
        Vec3d safeLocalVel = localVelocityBlocksPerTick == null ? Vec3d.ZERO : localVelocityBlocksPerTick;
        Vec3d scaledLocalVel = new Vec3d(
                safeLocalVel.x() * unitScale,
                safeLocalVel.y() * unitScale,
                safeLocalVel.z() * unitScale
        );
        double speed = Math.sqrt(
                scaledVel.x() * scaledVel.x()
                        + scaledVel.y() * scaledVel.y()
                        + scaledVel.z() * scaledVel.z()
        );
        boolean visualChanged = activeSubLevel != inSubLevel;
        activeSubLevel = inSubLevel;

        boolean changed = false;
        changed |= setOutApprox(host, slotIndex, "InSubLevel", WireValue.ofBoolean(inSubLevel));
        changed |= setOutApprox(host, slotIndex, "Position", WireValue.ofVector(globalPos));
        changed |= setOutApprox(host, slotIndex, "Velocity", WireValue.ofVector(scaledVel));
        changed |= setOutApprox(host, slotIndex, "Speed", WireValue.ofNumber(speed));
        changed |= setOutApprox(host, slotIndex, "Pitch", WireValue.ofNumber(orientation.pitchDeg()));
        changed |= setOutApprox(host, slotIndex, "Yaw", WireValue.ofNumber(orientation.yawDeg()));
        changed |= setOutApprox(host, slotIndex, "Roll", WireValue.ofNumber(orientation.rollDeg()));
        changed |= setOutApprox(host, slotIndex, "Heading", WireValue.ofNumber(orientation.headingDeg()));
        changed |= setOutApprox(host, slotIndex, "AngVel", WireValue.ofVector(angularVelDegPerSec));
        changed |= setOutApprox(host, slotIndex, "LocalVelocity", WireValue.ofVector(scaledLocalVel));
        changed |= setOutApprox(host, slotIndex, "SubLevel", WireValue.ofTarget(subLevelTarget));

        if (changed) {
            host.notifySlotOutputsChanged(slotIndex);
            host.markPersistenceDirty();
        }
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    private static boolean setOutApprox(ChipModuleHost host, int slotIndex, String portId, WireValue newValue) {
        WireValue sanitized = newValue == null ? WireValue.ZERO : newValue;
        WireValue prev = host.getSlotOutput(slotIndex, portId);
        if (prev != null && approxEqual(prev, sanitized)) {
            return false;
        }
        return host.setSlotOutput(slotIndex, portId, sanitized);
    }

    private static boolean approxEqual(WireValue a, WireValue b) {
        if (a.type() != b.type()) {
            return false;
        }
        if (a.type() == PortType.NUMBER) {
            return Math.abs(a.asNumber() - b.asNumber()) < 1e-4;
        }
        if (a.type() == PortType.VECTOR) {
            Vec3d va = a.asVector();
            Vec3d vb = b.asVector();
            return Math.abs(va.x() - vb.x()) < 1e-4
                    && Math.abs(va.y() - vb.y()) < 1e-4
                    && Math.abs(va.z() - vb.z()) < 1e-4;
        }
        return Objects.equals(a, b);
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.SABLE_VEHICLE_SENSOR;
    }

    @Override
    public String catalogEntryId() {
        return "block:sable_vehicle_sensor";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_2;
    }

    @Override
    public Item dropItem() {
        return ModItems.SABLE_VEHICLE_SENSOR.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        return ContraptionWireNode.VEHICLE_SENSOR_PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        return SlotVisual.of(activeSubLevel ? "vs_active" : "vs_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isVehicleSensorStateful(label, blocksPerSecond);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        Level level = host.hostLevel();
        if (!host.isContraptionHost() && level != null && !level.isClientSide) {
            applySnapshot(host, slotIndex, SableHelper.sampleTelemetry(level, host.hostPos()));
            host.refreshHostPollSchedule();
        }
    }

    @Override
    public void onAddedToBoard(ChipModuleHost host, int slotIndex) {
        Level level = host.hostLevel();
        if (!host.isContraptionHost() && level != null && !level.isClientSide) {
            applySnapshot(host, slotIndex, SableHelper.sampleTelemetry(level, host.hostPos()));
            host.refreshHostPollSchedule();
        }
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        if (!host.isContraptionHost()) {
            host.refreshHostPollSchedule();
        }
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        Level level = host.hostLevel();
        return (!host.isContraptionHost() && level != null && SableHelper.isInSubLevel(level, host.hostPos())) ? 1 : 0;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        Level level = host.hostLevel();
        if (host.isContraptionHost() || level == null || level.isClientSide) {
            return;
        }
        applySnapshot(host, slotIndex, SableHelper.sampleTelemetry(level, host.hostPos()));
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("BlocksPerSec", blocksPerSecond);
        tag.putBoolean("ActiveSub", activeSubLevel);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        blocksPerSecond = !tag.contains("BlocksPerSec") || tag.getBoolean("BlocksPerSec");
        activeSubLevel = tag.getBoolean("ActiveSub");
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        boolean bps = config.contains("BlocksPerSec") ? config.getBoolean("BlocksPerSec") : blocksPerSecond;
        String lbl = config.contains("Label") ? config.getString("Label") : host.getSlotLabel(slotIndex);
        configure(host, slotIndex, bps, lbl);
        return true;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        tag.putBoolean("BlocksPerSec", blocksPerSecond);
        tag.putString("Label", label);
        return true;
    }

    @Override
    public boolean readClipboard(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag tag,
            @Nullable Player player,
            boolean simulate
    ) {
        if (!tag.contains("BlocksPerSec")) {
            return false;
        }
        if (simulate) {
            return true;
        }
        configure(host, slotIndex, tag.getBoolean("BlocksPerSec"), tag.getString("Label"));
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String state = activeSubLevel ? "Sublevel" : "World";
        return label.isEmpty()
                ? slotPrefix + "Vehicle Sensor [" + state + "]"
                : slotPrefix + label + " [Sensor: " + state + "]";
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        return activeSubLevel ? "Sublevel Active" : "Static";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.literal(
                (activeSubLevel ? "Sublevel Active" : "Static World") + slotTag
                        + " | Units: " + (blocksPerSecond ? "m/s" : "m/tick"))
                .withStyle(activeSubLevel ? ChatFormatting.AQUA : ChatFormatting.GOLD));
        double spd = host.getSlotOutput(slotIndex, "Speed").asNumber();
        double pitch = host.getSlotOutput(slotIndex, "Pitch").asNumber();
        double hdg = host.getSlotOutput(slotIndex, "Heading").asNumber();
        double roll = host.getSlotOutput(slotIndex, "Roll").asNumber();
        lines.add(Component.literal(String.format(
                Locale.ROOT,
                "Spd: %.2f | Hdg: %.1f° | P/R: %.1f° / %.1f°",
                spd, hdg, pitch, roll
        )).withStyle(ChatFormatting.GREEN));
    }
}
