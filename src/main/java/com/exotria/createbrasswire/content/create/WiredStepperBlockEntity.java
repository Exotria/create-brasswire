package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.core.kinetic.ServoStepperLogic;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.List;

/**
 * Tier 2 split-shaft angle controller indexing shafts to exact {@code TargetAngle} degrees.
 */
public class WiredStepperBlockEntity extends AbstractWiredAngleControllerBlockEntity {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("TargetAngle", 0.0),
            PortSpec.numberInput("MaxRPM", ServoStepperLogic.DEFAULT_STEPPER_MAX_RPM),
            PortSpec.numberInput("Enable", 1.0),
            PortSpec.numberInput("Zero", 0.0).asAdvanced(),

            PortSpec.numberOutput("CurrentAngle"),
            PortSpec.numberOutput("AtTarget"),
            PortSpec.numberOutput("Moving"),
            PortSpec.numberOutput("ErrorAngle").asAdvanced()
    );

    public WiredStepperBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRED_STEPPER.get(), pos, state);
    }

    public WiredStepperBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    protected boolean supportsTorqueClutch() {
        return false;
    }

    @Override
    protected double deadbandDeg() {
        return ServoStepperLogic.STEPPER_DEADBAND_DEG;
    }

    @Override
    protected double defaultMaxRpm() {
        return ServoStepperLogic.DEFAULT_STEPPER_MAX_RPM;
    }

    @Override
    protected String displayTitle() {
        return "Wired Stepper";
    }

    @Override
    protected BooleanProperty activeProperty() {
        return WiredStepperBlock.ACTIVE;
    }
}
