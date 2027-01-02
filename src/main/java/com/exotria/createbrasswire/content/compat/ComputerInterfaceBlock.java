package com.exotria.createbrasswire.content.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 5C Unified {@code Computer Interface & Bundled Bus Bridge} block
 * ({@code computer_interface}).
 *
 * <p>Provides 8 typed Brasswire inputs ({@code In_1..In_8}), 8 typed Brasswire outputs
 * ({@code Out_1..Out_8}), and a 16-bit bundled color bus ({@code BusIn} / {@code BusOut}) for
 * external computer peripherals (CC: Tweaked, OpenComputers: Rebooted, OC2) and Project Red
 * bundled ribbon bridges—at {@code 0} idle server tick cost.
 */
public class ComputerInterfaceBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public ComputerInterfaceBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ComputerInterfaceBlockEntity(pos, state);
    }
}
