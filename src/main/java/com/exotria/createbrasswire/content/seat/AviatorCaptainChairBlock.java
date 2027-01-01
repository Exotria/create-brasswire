package com.exotria.createbrasswire.content.seat;

import com.exotria.createbrasswire.core.seat.SeatPoseSpec.BrasswireSeatStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * High-backed leather &amp; brass Aviator's Captain Chair bridge seat.
 */
public class AviatorCaptainChairBlock extends AbstractBrasswireSeatBlock {

    public AviatorCaptainChairBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BrasswireSeatStyle getSeatStyle() {
        return BrasswireSeatStyle.AVIATOR_CAPTAIN_CHAIR;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return Shapes.or(
                rotatedBox(2, 0, 2, 14, 6, 14, facing),
                rotatedBox(1, 6, 2, 15, 10, 14, facing),
                rotatedBox(1.5, 10, 11, 14.5, 16, 15, facing)
        );
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return Shapes.or(
                rotatedBox(2, 0, 2, 14, 6, 14, facing),
                rotatedBox(1.5, 6, 2, 14.5, 9.5, 14, facing)
        );
    }
}
