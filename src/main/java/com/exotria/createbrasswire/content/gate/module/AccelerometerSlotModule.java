package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.CompactSensorMath;
import com.exotria.createbrasswire.core.sensor.CompactSensorMath.AccelReading;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tier 2 3x3 {@code Accelerometer / Impact Sensor} ({@code chip:accelerometer}).
 *
 * <p>Measures linear acceleration {@code AccelVec (m/s²)}, scalar {@code GForce}, and emits a
 * 1-poll {@code Impact} pulse whenever {@code GForce >= Threshold} (default {@code 2.5 G}).
 */
public final class AccelerometerSlotModule implements ChipSlotModule {

    private static final int ACTIVE_POLL_TICKS = 2;
    private static final int IDLE_POLL_TICKS = 20;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Threshold", CompactSensorMath.DEFAULT_IMPACT_G).asAdvanced(),

            PortSpec.vectorOutput("AccelVec"),
            PortSpec.numberOutput("GForce"),
            PortSpec.numberOutput("Impact")
    );

    private double impactThresholdG = CompactSensorMath.DEFAULT_IMPACT_G;
    private Vec3d prevVelMps = null;
    private long prevSampleTick = Long.MIN_VALUE;
    private double lastGForce = 0.0;
    private boolean lastImpact = false;
    private boolean inSubLevel = false;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.ACCELEROMETER; }

    @Override
    public String catalogEntryId() { return "chip:accelerometer"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_2; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return lastImpact
                ? new SlotVisual(true, "accelerometer_impact", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("accelerometer_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        double thr = context.getInput("Threshold").asNumber();
        impactThresholdG = (Double.isFinite(thr) && thr > 0.05) ? thr : CompactSensorMath.DEFAULT_IMPACT_G;
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        if (host.isContraptionHost()) {
            return 0;
        }
        return inSubLevel ? ACTIVE_POLL_TICKS : IDLE_POLL_TICKS;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (!(host.hostLevel() instanceof ServerLevel sl)) {
            return;
        }
        SableHelper.TelemetrySnapshot snap = SableHelper.sampleTelemetry(sl, host.hostPos());
        boolean wasSub = inSubLevel;
        inSubLevel = snap.inSubLevel();
        if (wasSub != inSubLevel) {
            host.refreshHostPollSchedule();
        }
        Vec3d velTick = snap.velocityBlocksPerTick();
        Vec3d currVelMps = new Vec3d(velTick.x() * 20.0, velTick.y() * 20.0, velTick.z() * 20.0);

        AccelReading reading;
        if (prevVelMps == null || prevSampleTick == Long.MIN_VALUE || gameTime <= prevSampleTick) {
            reading = new AccelReading(Vec3d.ZERO, 0.0, false);
        } else {
            double dt = (gameTime - prevSampleTick) / 20.0;
            reading = CompactSensorMath.computeAcceleration(prevVelMps, currVelMps, dt, impactThresholdG);
        }
        prevVelMps = currVelMps;
        prevSampleTick = gameTime;

        boolean visualChanged = lastImpact != reading.impactTriggered();
        lastGForce = reading.gForce();
        lastImpact = reading.impactTriggered();

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "AccelVec", WireValue.ofVector(reading.accelMps2()));
        changed |= host.setSlotOutput(slotIndex, "GForce", WireValue.ofNumber(reading.gForce()));
        changed |= host.setSlotOutput(slotIndex, "Impact", WireValue.ofBoolean(reading.impactTriggered()));

        if (changed) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putDouble("LastG", lastGForce);
        tag.putBoolean("Imp", lastImpact);
        if (!clientSync) {
            tag.putDouble("Thr", impactThresholdG);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        lastGForce = Math.max(0.0, tag.getDouble("LastG"));
        lastImpact = tag.getBoolean("Imp");
        impactThresholdG = tag.contains("Thr") ? tag.getDouble("Thr") : CompactSensorMath.DEFAULT_IMPACT_G;
        prevVelMps = null;
        prevSampleTick = Long.MIN_VALUE;
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return slotPrefix + ((label == null || label.isBlank()) ? "Accelerometer" : label);
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        return String.format(Locale.ROOT, "[%.2f G%s]", lastGForce, lastImpact ? " IMPACT" : "");
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Accelerometer" : label;
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(String.format(Locale.ROOT, "[%.2f G]", lastGForce))
                        .withStyle(lastImpact ? ChatFormatting.RED : ChatFormatting.AQUA)));
    }
}
