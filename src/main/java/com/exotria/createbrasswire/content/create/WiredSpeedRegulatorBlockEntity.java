package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.core.kinetic.SpeedRegulatorLogic;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Create-linked proportional speed regulator with quantized 5 Hz kinetic updates and instant
 * stop, start-from-zero, and sign-reversal bypass (primary actuator for PID loops).
 */
public class WiredSpeedRegulatorBlockEntity extends AbstractWiredSplitShaftBlockEntity {

    private static final int SCHEMA_VERSION = 1;
    private static final double TELEMETRY_EPSILON = 1e-3;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("TargetRPM", 0.0),
            PortSpec.numberInput("Enable", 1.0),
            PortSpec.numberOutput("ActualRPM"),
            PortSpec.numberOutput("Overstressed"),
            PortSpec.numberOutput("StressRatio")
    );

    private double desiredQuantizedRpm = 0.0;
    private double appliedTargetRpm = 0.0;
    private boolean enabled = true;
    private long lastKineticCommitTick = Long.MIN_VALUE;
    private boolean pendingKineticUpdate = false;

    private double lastActualRpm = Double.NaN;
    private boolean lastOverstressed = false;
    private double lastStressRatio = Double.NaN;

    public WiredSpeedRegulatorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRED_SPEED_REGULATOR.get(), pos, state);
    }

    public WiredSpeedRegulatorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public double getAppliedTargetRpm() {
        return appliedTargetRpm;
    }

    public boolean isEnabledState() {
        return enabled;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean nextEnabled = context.getInput("Enable").asBoolean();
        double nextDesired = SpeedRegulatorLogic.sanitizeTargetRpm(
                context.getInput("TargetRPM").asNumber(), nextEnabled);

        boolean stateChanged = (nextEnabled != enabled)
                || Math.abs(nextDesired - desiredQuantizedRpm) >= SpeedRegulatorLogic.RPM_EPSILON;
        enabled = nextEnabled;
        desiredQuantizedRpm = nextDesired;

        if (level != null && !level.isClientSide) {
            long now = level.getGameTime();
            if (SpeedRegulatorLogic.shouldCommitUpdate(appliedTargetRpm, desiredQuantizedRpm, lastKineticCommitTick, now)) {
                commitKineticTarget(now);
            } else if (Math.abs(appliedTargetRpm - desiredQuantizedRpm) >= SpeedRegulatorLogic.RPM_EPSILON) {
                pendingKineticUpdate = true;
            }
            refreshTelemetryOutputs();
        }
        if (stateChanged) {
            setChanged();
        }
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) {
            return;
        }
        long now = level.getGameTime();
        if (pendingKineticUpdate
                && SpeedRegulatorLogic.shouldCommitUpdate(appliedTargetRpm, desiredQuantizedRpm, lastKineticCommitTick, now)) {
            commitKineticTarget(now);
        }
        refreshTelemetryOutputs();
    }

    private void commitKineticTarget(long now) {
        appliedTargetRpm = desiredQuantizedRpm;
        lastKineticCommitTick = now;
        pendingKineticUpdate = false;

        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            boolean shouldBeActive = enabled && Math.abs(appliedTargetRpm) >= SpeedRegulatorLogic.RPM_EPSILON;
            if (state.hasProperty(WiredSpeedRegulatorBlock.ACTIVE)
                    && state.getValue(WiredSpeedRegulatorBlock.ACTIVE) != shouldBeActive) {
                level.setBlock(worldPosition, state.setValue(WiredSpeedRegulatorBlock.ACTIVE, shouldBeActive), Block.UPDATE_CLIENTS);
            }
        }
        scheduleKineticRepropagation();
        setChanged();
        sendData();
    }

    @Override
    public float getRotationSpeedModifier(Direction face) {
        if (!hasSource() || face == getSourceFacing()) {
            return 1.0f;
        }
        if (!enabled) {
            return 0.0f;
        }
        return SpeedRegulatorLogic.computeRotationModifier(getTheoreticalSpeed(), appliedTargetRpm);
    }

    private float computeCurrentOutputModifier() {
        if (!hasSource() || !enabled) {
            return 0.0f;
        }
        return SpeedRegulatorLogic.computeRotationModifier(getTheoreticalSpeed(), appliedTargetRpm);
    }

    @Override
    public void onSpeedChanged(float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        if (level != null && !level.isClientSide) {
            refreshTelemetryOutputs();
        }
    }

    @Override
    public void updateFromNetwork(float maxStress, float currentStress, int networkSize) {
        super.updateFromNetwork(maxStress, currentStress, networkSize);
        if (level != null && !level.isClientSide) {
            refreshTelemetryOutputs();
        }
    }

    private void refreshTelemetryOutputs() {
        float mod = computeCurrentOutputModifier();
        double actualRpm = SpeedRegulatorLogic.computeActualOutputRpm(getSpeed(), isOverStressed(), mod);
        boolean isOver = isOverStressed();
        double stressRatio = SpeedRegulatorLogic.computeStressRatio(this.stress, this.capacity);

        boolean changed = false;
        if (Double.isNaN(lastActualRpm) || Math.abs(actualRpm - lastActualRpm) >= TELEMETRY_EPSILON) {
            lastActualRpm = actualRpm;
            changed |= setOutput("ActualRPM", WireValue.ofNumber(actualRpm));
        }
        if (isOver != lastOverstressed || !outputs.containsKey("Overstressed")) {
            lastOverstressed = isOver;
            changed |= setOutput("Overstressed", WireValue.ofBoolean(isOver));
        }
        if (Double.isNaN(lastStressRatio) || Math.abs(stressRatio - lastStressRatio) >= TELEMETRY_EPSILON) {
            lastStressRatio = stressRatio;
            changed |= setOutput("StressRatio", WireValue.ofNumber(stressRatio));
        }
        if (changed) {
            notifyWireOutputsChanged();
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean base = super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        float mod = computeCurrentOutputModifier();
        double actualRpm = SpeedRegulatorLogic.computeActualOutputRpm(getSpeed(), isOverStressed(), mod);
        String stateLabel = isOverStressed() ? "Overstressed" : (!enabled ? "Disabled" : (Math.abs(appliedTargetRpm) >= SpeedRegulatorLogic.RPM_EPSILON ? "Active" : "Idle"));
        ChatFormatting stateColor = isOverStressed() ? ChatFormatting.RED : (!enabled ? ChatFormatting.GRAY : (Math.abs(appliedTargetRpm) >= SpeedRegulatorLogic.RPM_EPSILON ? ChatFormatting.GREEN : ChatFormatting.GOLD));

        tooltip.add(Component.literal("    Brasswire Speed Regulator").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Target: " + Math.round(appliedTargetRpm) + " RPM | Output: " + Math.round(actualRpm) + " RPM")
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal("    State: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(stateLabel).withStyle(stateColor)));
        return base || true;
    }

    @Override
    public String getInspectTitle(int slot) {
        return "Wired Speed Regulator";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        if (isOverStressed()) {
            return "[Overstressed]";
        }
        if (!enabled) {
            return "[Disabled]";
        }
        return Math.abs(appliedTargetRpm) >= SpeedRegulatorLogic.RPM_EPSILON ? "[Active]" : "[Idle]";
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("RegVer", SCHEMA_VERSION);
        tag.putBoolean("Enabled", enabled);
        tag.putDouble("DesiredRpm", desiredQuantizedRpm);
        tag.putDouble("AppliedRpm", appliedTargetRpm);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        desiredQuantizedRpm = tag.contains("DesiredRpm")
                ? SpeedRegulatorLogic.sanitizeTargetRpm(tag.getDouble("DesiredRpm"), enabled)
                : 0.0;
        appliedTargetRpm = tag.contains("AppliedRpm")
                ? SpeedRegulatorLogic.sanitizeTargetRpm(tag.getDouble("AppliedRpm"), enabled)
                : 0.0;
        lastActualRpm = Double.NaN;
        lastStressRatio = Double.NaN;
    }
}
