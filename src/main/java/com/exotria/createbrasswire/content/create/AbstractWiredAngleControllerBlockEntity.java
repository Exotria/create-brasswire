package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.core.kinetic.ServoStepperLogic;
import com.exotria.createbrasswire.core.kinetic.ServoStepperLogic.AngleStepResult;
import com.exotria.createbrasswire.core.kinetic.SpeedRegulatorLogic;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.List;

/**
 * Shared base for closed-loop split-shaft angle controllers (Wired Stepper and Tier 3 Precision Servo).
 */
public abstract class AbstractWiredAngleControllerBlockEntity extends AbstractWiredSplitShaftBlockEntity {

    private static final int SCHEMA_VERSION = 1;
    private static final double ANGLE_EPSILON = 0.05;
    private static final double TORQUE_EPSILON = 0.1;

    protected double targetAngleDeg = 0.0;
    protected double currentAngleDeg = 0.0;
    protected double maxRpm;
    protected double maxSu = 0.0;
    protected boolean enabled = true;
    protected boolean lastZeroInput = false;

    protected double appliedRpm = 0.0;
    protected long lastKineticCommitTick = Long.MIN_VALUE;

    protected boolean atTarget = true;
    protected boolean moving = false;
    protected boolean slipping = false;
    protected long slipUntilTick = Long.MIN_VALUE;

    private double lastReportedAngle = Double.NaN;
    private double lastReportedError = Double.NaN;
    private double lastReportedTorque = Double.NaN;
    private boolean lastReportedAtTarget = true;
    private boolean lastReportedMoving = false;
    private boolean lastReportedSlipping = false;
    private boolean telemetryInitialized = false;

    protected AbstractWiredAngleControllerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.maxRpm = defaultMaxRpm();
    }

    protected abstract boolean supportsTorqueClutch();

    protected abstract double deadbandDeg();

    protected abstract double defaultMaxRpm();

    protected abstract String displayTitle();

    protected abstract BooleanProperty activeProperty();

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        enabled = context.getInput("Enable").asBoolean();
        targetAngleDeg = ServoStepperLogic.sanitizeAngle(context.getInput("TargetAngle").asNumber());
        maxRpm = ServoStepperLogic.sanitizeMaxRpm(context.getInput("MaxRPM").asNumber(), defaultMaxRpm());
        if (supportsTorqueClutch()) {
            maxSu = ServoStepperLogic.sanitizeMaxSu(context.getInput("MaxSU").asNumber());
        }

        boolean zeroNow = context.getInput("Zero").asBoolean();
        if (zeroNow && !lastZeroInput) {
            currentAngleDeg = 0.0;
            targetAngleDeg = 0.0;
            appliedRpm = 0.0;
            atTarget = true;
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

    private void stepAndCommit(long now, boolean integrateAngle) {
        boolean hasPower = hasSource() && !isOverStressed() && Math.abs(getSpeed()) >= SpeedRegulatorLogic.MODIFIER_EPSILON;

        boolean clutchActive = false;
        if (supportsTorqueClutch()) {
            if (ServoStepperLogic.shouldClutchSlip(maxSu, this.stress, isOverStressed())) {
                slipUntilTick = now + ServoStepperLogic.CLUTCH_REENGAGE_TICKS;
            }
            clutchActive = now < slipUntilTick;
        }

        double currentOutRpm = integrateAngle
                ? SpeedRegulatorLogic.computeActualOutputRpm(getSpeed(), isOverStressed(), computeOutputModifier())
                : 0.0;

        AngleStepResult step = ServoStepperLogic.computeStep(
                currentAngleDeg,
                targetAngleDeg,
                maxRpm,
                deadbandDeg(),
                enabled,
                hasPower,
                clutchActive,
                currentOutRpm
        );

        currentAngleDeg = step.nextAngleDeg();
        atTarget = step.atTarget();
        moving = step.moving();
        slipping = step.slipping();

        if (SpeedRegulatorLogic.shouldCommitUpdate(appliedRpm, step.commandRpm(), lastKineticCommitTick, now)) {
            appliedRpm = step.commandRpm();
            lastKineticCommitTick = now;

            BlockState state = getBlockState();
            BooleanProperty activeProp = activeProperty();
            boolean shouldBeActive = enabled && !slipping && Math.abs(appliedRpm) >= SpeedRegulatorLogic.RPM_EPSILON;
            if (state.hasProperty(activeProp) && state.getValue(activeProp) != shouldBeActive) {
                level.setBlock(worldPosition, state.setValue(activeProp, shouldBeActive), Block.UPDATE_CLIENTS);
            }
            scheduleKineticRepropagation();
            setChanged();
            sendData();
        }

        refreshTelemetryOutputs();
    }

    private float computeOutputModifier() {
        if (!hasSource() || !enabled || slipping) {
            return 0.0f;
        }
        return SpeedRegulatorLogic.computeRotationModifier(getTheoreticalSpeed(), appliedRpm);
    }

    @Override
    public float getRotationSpeedModifier(Direction face) {
        if (!hasSource() || face == getSourceFacing()) {
            return 1.0f;
        }
        if (!enabled || slipping) {
            return 0.0f;
        }
        return SpeedRegulatorLogic.computeRotationModifier(getTheoreticalSpeed(), appliedRpm);
    }

    private void refreshTelemetryOutputs() {
        boolean changed = false;
        if (!telemetryInitialized || Math.abs(currentAngleDeg - lastReportedAngle) >= ANGLE_EPSILON) {
            lastReportedAngle = currentAngleDeg;
            changed |= setOutput("CurrentAngle", WireValue.ofNumber(currentAngleDeg));
        }
        if (!telemetryInitialized || atTarget != lastReportedAtTarget) {
            lastReportedAtTarget = atTarget;
            changed |= setOutput("AtTarget", WireValue.ofBoolean(atTarget));
        }
        if (!telemetryInitialized || moving != lastReportedMoving) {
            lastReportedMoving = moving;
            changed |= setOutput("Moving", WireValue.ofBoolean(moving));
        }

        if (supportsTorqueClutch()) {
            if (!telemetryInitialized || slipping != lastReportedSlipping) {
                lastReportedSlipping = slipping;
                changed |= setOutput("Slipping", WireValue.ofBoolean(slipping));
            }
            double torqueLoad = Float.isFinite(this.stress) ? Math.max(0.0, this.stress) : 0.0;
            if (!telemetryInitialized || Math.abs(torqueLoad - lastReportedTorque) >= TORQUE_EPSILON) {
                lastReportedTorque = torqueLoad;
                changed |= setOutput("TorqueLoad", WireValue.ofNumber(torqueLoad));
            }
        } else {
            double err = targetAngleDeg - currentAngleDeg;
            if (!telemetryInitialized || Math.abs(err - lastReportedError) >= ANGLE_EPSILON) {
                lastReportedError = err;
                changed |= setOutput("ErrorAngle", WireValue.ofNumber(err));
            }
        }

        telemetryInitialized = true;
        if (changed) {
            notifyWireOutputsChanged();
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean base = super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        String stateText = slipping ? "Slipping (MaxSU)" : (!enabled ? "Disabled" : (atTarget ? "At Target" : (moving ? "Moving" : "Waiting Power")));
        ChatFormatting stateColor = slipping ? ChatFormatting.RED : (!enabled ? ChatFormatting.GRAY : (atTarget ? ChatFormatting.GREEN : ChatFormatting.GOLD));

        tooltip.add(Component.literal("    " + displayTitle()).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(java.util.Locale.ROOT,
                "    Target: %.1f° | Current: %.1f°", targetAngleDeg, currentAngleDeg))
                .withStyle(ChatFormatting.AQUA));
        if (supportsTorqueClutch() && maxSu > 0.0) {
            tooltip.add(Component.literal(String.format(java.util.Locale.ROOT,
                    "    Torque Limit: %.0f SU", maxSu)).withStyle(ChatFormatting.YELLOW));
        }
        tooltip.add(Component.literal("    State: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(stateText).withStyle(stateColor)));
        return base || true;
    }

    @Override
    public String getInspectTitle(int slot) {
        return displayTitle();
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        if (slipping) return "[Slipping]";
        if (!enabled) return "[Disabled]";
        if (atTarget) return "[At Target]";
        return moving ? "[Moving]" : "[Idle]";
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("AngVer", SCHEMA_VERSION);
        tag.putDouble("TargetAngle", targetAngleDeg);
        tag.putDouble("CurrentAngle", currentAngleDeg);
        tag.putDouble("MaxRpm", maxRpm);
        if (supportsTorqueClutch()) {
            tag.putDouble("MaxSu", maxSu);
            tag.putBoolean("Slipping", slipping);
        }
        tag.putBoolean("Enabled", enabled);
        tag.putDouble("AppliedRpm", appliedRpm);
        tag.putBoolean("AtTarget", atTarget);
        tag.putBoolean("Moving", moving);
        if (!clientPacket && lastZeroInput) {
            tag.putBoolean("LastZero", true);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        targetAngleDeg = ServoStepperLogic.sanitizeAngle(tag.getDouble("TargetAngle"));
        currentAngleDeg = ServoStepperLogic.sanitizeAngle(tag.getDouble("CurrentAngle"));
        maxRpm = tag.contains("MaxRpm")
                ? ServoStepperLogic.sanitizeMaxRpm(tag.getDouble("MaxRpm"), defaultMaxRpm())
                : defaultMaxRpm();
        maxSu = supportsTorqueClutch() ? ServoStepperLogic.sanitizeMaxSu(tag.getDouble("MaxSu")) : 0.0;
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        appliedRpm = tag.contains("AppliedRpm")
                ? SpeedRegulatorLogic.sanitizeTargetRpm(tag.getDouble("AppliedRpm"), enabled)
                : 0.0;
        atTarget = !tag.contains("AtTarget") || tag.getBoolean("AtTarget");
        moving = tag.getBoolean("Moving");
        slipping = supportsTorqueClutch() && tag.getBoolean("Slipping");
        lastZeroInput = !clientPacket && tag.getBoolean("LastZero");
        telemetryInitialized = false;
    }
}
