package com.exotria.createbrasswire.content.cockpit;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Full-block cockpit Brass Throttle Lever with 5 visual handle positions and direct-drag analog output.
 */
public class BrassThrottleLeverBlock extends AbstractFullAnalogControlBlock {

    public BrassThrottleLeverBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrassThrottleLeverBlockEntity(pos, state);
    }
}
