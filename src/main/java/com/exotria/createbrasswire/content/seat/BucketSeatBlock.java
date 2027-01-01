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
 * Compact exposed steel-frame racing/cockpit Bucket Seat with burnished brass roll-bar hoop.
 */
public class BucketSeatBlock extends AbstractBrasswireSeatBlock {

    public BucketSeatBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BrasswireSeatStyle getSeatStyle() {
        return BrasswireSeatStyle.BUCKET_SEAT;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return Shapes.or(
                rotatedBox(2, 0, 2, 14, 5, 14, facing),
                rotatedBox(1.5, 5, 2, 14.5, 8.5, 14, facing),
                rotatedBox(2, 8.5, 11.5, 14, 16, 15, facing)
        );
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return Shapes.or(
                rotatedBox(2, 0, 2, 14, 5, 14, facing),
                rotatedBox(2, 5, 2, 14, 8, 14, facing)
        );
    }
}
