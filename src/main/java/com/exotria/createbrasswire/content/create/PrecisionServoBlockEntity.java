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
 * Tier 3 split-shaft Precision Servo with {@code 0.1°} deadband and {@code MaxSU} torque-limiting clutch.
 */
public class PrecisionServoBlockEntity extends AbstractWiredAngleControllerBlockEntity {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("TargetAngle", 0.0),
            PortSpec.numberInput("MaxRPM", ServoStepperLogic.DEFAULT_SERVO_MAX_RPM),
            PortSpec.numberInput("MaxSU", 0.0),
            PortSpec.numberInput("Enable", 1.0),
            PortSpec.numberInput("Zero", 0.0).asAdvanced(),

            PortSpec.numberOutput("CurrentAngle"),
            PortSpec.numberOutput("AtTarget"),
            PortSpec.numberOutput("Moving"),
            PortSpec.numberOutput("Slipping").asAdvanced(),
            PortSpec.numberOutput("TorqueLoad").asAdvanced()
    );

    public PrecisionServoBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PRECISION_SERVO.get(), pos, state);
    }

    public PrecisionServoBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    protected boolean supportsTorqueClutch() {
        return true;
    }

    @Override
    protected double deadbandDeg() {
        return ServoStepperLogic.SERVO_DEADBAND_DEG;
    }

    @Override
    protected double defaultMaxRpm() {
        return ServoStepperLogic.DEFAULT_SERVO_MAX_RPM;
    }

    @Override
    protected String displayTitle() {
        return "Precision Servo";
    }

    @Override
    protected BooleanProperty activeProperty() {
        return PrecisionServoBlock.ACTIVE;
    }
}
