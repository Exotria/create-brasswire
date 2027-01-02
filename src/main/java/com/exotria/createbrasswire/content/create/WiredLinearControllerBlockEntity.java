package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.core.kinetic.LinearControllerLogic;
import com.exotria.createbrasswire.core.kinetic.LinearControllerLogic.LinearStepResult;
import com.exotria.createbrasswire.core.kinetic.SpeedRegulatorLogic;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.contraptions.piston.LinearActuatorBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Tier 2 split-shaft linear extension controller driving Create Mechanical Pistons, Gantries, and
 * Rope / Elevator Pulleys to an exact {@code TargetExtension} (blocks).
 *
 * <p>When directly adjacent to a Create {@link LinearActuatorBlockEntity} (Piston or Pulley) on
 * the output shaft side, reads its exact live {@code offset} for drift-free closed-loop feedback;
 * otherwise integrates Create's {@code rpm / 512.0} linear speed for Gantry Shafts and indirect
 * shaft chains.
 */
public class WiredLinearControllerBlockEntity extends AbstractWiredSplitShaftBlockEntity {

    private static final int SCHEMA_VERSION = 1;
    private static final double EXTENSION_EPSILON = 0.01;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("TargetExtension", 0.0),
            PortSpec.numberInput("MaxRPM", LinearControllerLogic.DEFAULT_MAX_RPM),
            PortSpec.numberInput("Enable", 1.0),
            PortSpec.numberInput("Zero", 0.0).asAdvanced(),
            PortSpec.numberInput("Invert", 0.0).asAdvanced(),

            PortSpec.numberOutput("CurrentExtension"),
            PortSpec.numberOutput("AtTarget"),
            PortSpec.numberOutput("Moving"),
            PortSpec.numberOutput("ErrorBlocks").asAdvanced()
    );

    private double targetExtension = 0.0;
    private double currentExtension = 0.0;
    private double maxRpm = LinearControllerLogic.DEFAULT_MAX_RPM;
    private boolean enabled = true;
    private boolean invertDirection = false;
    private boolean lastZeroInput = false;
    private boolean directActuatorFeedback = false;

    private double appliedRpm = 0.0;
    private long lastKineticCommitTick = Long.MIN_VALUE;

    private boolean atTarget = true;
    private boolean moving = false;

    private double lastReportedExtension = Double.NaN;
    private double lastReportedError = Double.NaN;
    private boolean lastReportedAtTarget = true;
    private boolean lastReportedMoving = false;
    private boolean telemetryInitialized = false;

    public WiredLinearControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRED_LINEAR_CONTROLLER.get(), pos, state);
    }

    public WiredLinearControllerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        enabled = context.getInput("Enable").asBoolean();
        targetExtension = LinearControllerLogic.sanitizeExtension(context.getInput("TargetExtension").asNumber());
        maxRpm = LinearControllerLogic.sanitizeMaxRpm(context.getInput("MaxRPM").asNumber());
        invertDirection = context.getInput("Invert").asBoolean();

        boolean zeroNow = context.getInput("Zero").asBoolean();
        if (zeroNow && !lastZeroInput) {
            currentExtension = 0.0;
            appliedRpm = 0.0;
            atTarget = Math.abs(targetExtension) <= LinearControllerLogic.DEADBAND_BLOCKS;
            moving = false;
        }
        lastZeroInput = zeroNow;

        if (level != null && !level.isClientSide) {
            stepAndCommit(level.getGameTime(), false);
        }
        setChanged();
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) {
            return;
        }
        stepAndCommit(level.getGameTime(), true);
    }

    @Nullable
    private LinearActuatorBlockEntity findCoupledActuator() {
        if (level == null) {
            return null;
        }
        Direction src = hasSource() ? getSourceFacing() : null;
        Direction.Axis axis = getBlockState().hasProperty(WiredLinearControllerBlock.AXIS)
                ? getBlockState().getValue(WiredLinearControllerBlock.AXIS)
                : Direction.Axis.Y;
        Direction posDir = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        Direction negDir = posDir.getOpposite();
        Direction[] candidates = (src == posDir)
                ? new Direction[]{negDir}
                : (src == negDir)
                ? new Direction[]{posDir}
                : new Direction[]{posDir, negDir};
        for (Direction dir : candidates) {
            BlockPos neighbor = worldPosition.relative(dir);
            if (!level.isLoaded(neighbor)) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(neighbor);
            if (be instanceof LinearActuatorBlockEntity actuator && !actuator.isRemoved()) {
                return actuator;
            }
        }
        return null;
    }

    private void stepAndCommit(long now, boolean integrate) {
        boolean hasPower = hasSource() && !isOverStressed() && Math.abs(getSpeed()) >= SpeedRegulatorLogic.MODIFIER_EPSILON;

        LinearActuatorBlockEntity coupled = findCoupledActuator();
        directActuatorFeedback = coupled != null;
        if (coupled != null) {
            currentExtension = LinearControllerLogic.sanitizeExtension(coupled.offset);
        }

        double currentOutRpm = integrate
                ? SpeedRegulatorLogic.computeActualOutputRpm(getSpeed(), isOverStressed(), computeOutputModifier())
                : 0.0;

        LinearStepResult step = LinearControllerLogic.computeStep(
                currentExtension,
                targetExtension,
                maxRpm,
                enabled,
                hasPower,
                invertDirection,
                directActuatorFeedback,
                currentOutRpm
        );

        currentExtension = step.nextExtension();
        atTarget = step.atTarget();
        moving = step.moving() || (coupled != null && coupled.running && Math.abs(appliedRpm) >= SpeedRegulatorLogic.RPM_EPSILON);

        if (SpeedRegulatorLogic.shouldCommitUpdate(appliedRpm, step.commandRpm(), lastKineticCommitTick, now)) {
            appliedRpm = step.commandRpm();
            lastKineticCommitTick = now;

            BlockState state = getBlockState();
            boolean shouldBeActive = enabled && Math.abs(appliedRpm) >= SpeedRegulatorLogic.RPM_EPSILON;
            if (state.hasProperty(WiredLinearControllerBlock.ACTIVE)
                    && state.getValue(WiredLinearControllerBlock.ACTIVE) != shouldBeActive) {
                level.setBlock(worldPosition, state.setValue(WiredLinearControllerBlock.ACTIVE, shouldBeActive), Block.UPDATE_CLIENTS);
            }
            scheduleKineticRepropagation();
            setChanged();
            sendData();
        }

        refreshTelemetryOutputs();
    }

    private float computeOutputModifier() {
        if (!hasSource() || !enabled) {
            return 0.0f;
        }
        return SpeedRegulatorLogic.computeRotationModifier(getTheoreticalSpeed(), appliedRpm);
    }

    @Override
    public float getRotationSpeedModifier(Direction face) {
        if (!hasSource() || face == getSourceFacing()) {
            return 1.0f;
        }
        if (!enabled) {
            return 0.0f;
        }
        return SpeedRegulatorLogic.computeRotationModifier(getTheoreticalSpeed(), appliedRpm);
    }

    private void refreshTelemetryOutputs() {
        boolean changed = false;
        if (!telemetryInitialized || Math.abs(currentExtension - lastReportedExtension) >= EXTENSION_EPSILON) {
            lastReportedExtension = currentExtension;
            changed |= setOutput("CurrentExtension", WireValue.ofNumber(currentExtension));
        }
        if (!telemetryInitialized || atTarget != lastReportedAtTarget) {
            lastReportedAtTarget = atTarget;
            changed |= setOutput("AtTarget", WireValue.ofBoolean(atTarget));
        }
        if (!telemetryInitialized || moving != lastReportedMoving) {
            lastReportedMoving = moving;
            changed |= setOutput("Moving", WireValue.ofBoolean(moving));
        }
        double err = targetExtension - currentExtension;
        if (!telemetryInitialized || Math.abs(err - lastReportedError) >= EXTENSION_EPSILON) {
            lastReportedError = err;
            changed |= setOutput("ErrorBlocks", WireValue.ofNumber(err));
        }
        telemetryInitialized = true;
        if (changed) {
            notifyWireOutputsChanged();
        }
    }

    @Override
    public String getInspectTitle(int slot) {
        return "Wired Linear Controller";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        if (!enabled) return "[Disabled]";
        if (atTarget) return "[At Target]";
        return moving ? "[Moving]" : "[Idle]";
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("LinVer", SCHEMA_VERSION);
        tag.putDouble("TargetExt", targetExtension);
        tag.putDouble("CurrentExt", currentExtension);
        tag.putDouble("MaxRPM", maxRpm);
        tag.putDouble("AppliedRPM", appliedRpm);
        tag.putBoolean("Enabled", enabled);
        tag.putBoolean("Invert", invertDirection);
        tag.putBoolean("AtTarget", atTarget);
        tag.putBoolean("Moving", moving);
        tag.putBoolean("DirectFb", directActuatorFeedback);
        if (!clientPacket && lastZeroInput) {
            tag.putBoolean("LastZero", true);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        targetExtension = LinearControllerLogic.sanitizeExtension(tag.getDouble("TargetExt"));
        currentExtension = LinearControllerLogic.sanitizeExtension(tag.getDouble("CurrentExt"));
        maxRpm = tag.contains("MaxRPM")
                ? LinearControllerLogic.sanitizeMaxRpm(tag.getDouble("MaxRPM"))
                : LinearControllerLogic.DEFAULT_MAX_RPM;
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        appliedRpm = tag.contains("AppliedRPM")
                ? SpeedRegulatorLogic.sanitizeTargetRpm(tag.getDouble("AppliedRPM"), enabled)
                : 0.0;
        invertDirection = tag.getBoolean("Invert");
        atTarget = !tag.contains("AtTarget") || tag.getBoolean("AtTarget");
        moving = tag.getBoolean("Moving");
        directActuatorFeedback = tag.getBoolean("DirectFb");
        lastZeroInput = !clientPacket && tag.getBoolean("LastZero");
        telemetryInitialized = false;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        tooltip.add(Component.literal("    Wired Linear Controller").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                "    Extension: %.2f / %.2f blk (%s)",
                currentExtension, targetExtension,
                directActuatorFeedback ? "Direct Feedback" : "Integrated"))
                .withStyle(ChatFormatting.AQUA));
        String status = !enabled ? "Disabled" : (atTarget ? "At Target" : (moving ? "Moving" : "Idle"));
        ChatFormatting col = !enabled ? ChatFormatting.GRAY : (atTarget ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        tooltip.add(Component.literal("    Status: " + status).withStyle(col));
        return true;
    }
}
