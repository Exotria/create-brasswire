package com.exotria.createbrasswire.content.io;

import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Visual lamp/readout indicator node. Deliberately avoids blockstate light-level churn
 * to prevent server/client relighting storms on rapidly oscillating signals.
 */
public class WireIndicatorBlock extends AbstractWireBlock {

    public WireIndicatorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireIndicatorBlockEntity(pos, state);
    }
}
