package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.kinetics.RotationPropagator;
import com.simibubi.create.content.kinetics.base.AbstractEncasedShaftBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Encased split-shaft block for the Wired Linear Controller, driving Create Mechanical Pistons,
 * Gantries, and Rope / Elevator Pulleys to an exact {@code TargetExtension} in blocks.
 */
public class WiredLinearControllerBlock extends AbstractEncasedShaftBlock implements IBE<WiredLinearControllerBlockEntity> {

    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    public WiredLinearControllerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ACTIVE);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof KineticBlockEntity kbe) {
            RotationPropagator.handleAdded(level, pos, kbe);
        }
    }

    @Override
    public Class<WiredLinearControllerBlockEntity> getBlockEntityClass() {
        return WiredLinearControllerBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends WiredLinearControllerBlockEntity> getBlockEntityType() {
        return ModBlockEntities.WIRED_LINEAR_CONTROLLER.get();
    }
}
