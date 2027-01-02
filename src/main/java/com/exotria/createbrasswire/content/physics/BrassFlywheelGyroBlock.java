package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Create SU/RPM-powered {@code Brass Flywheel Gyro / Reaction Wheel} ({@code brass_flywheel_gyro}).
 *
 * <p>Spins an internal brass flywheel off onboard Create rotational power (rear shaft) to store
 * angular momentum and apply bounded survival stabilization / attitude torque without burning
 * thruster fuel continuously.
 */
public class BrassFlywheelGyroBlock extends HorizontalKineticBlock implements IBE<BrassFlywheelGyroBlockEntity> {

    public BrassFlywheelGyroBlock(Properties properties) {
        super(properties);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(HORIZONTAL_FACING).getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(HORIZONTAL_FACING).getOpposite();
    }

    @Override
    public Class<BrassFlywheelGyroBlockEntity> getBlockEntityClass() {
        return BrassFlywheelGyroBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends BrassFlywheelGyroBlockEntity> getBlockEntityType() {
        return ModBlockEntities.BRASS_FLYWHEEL_GYRO.get();
    }
}
