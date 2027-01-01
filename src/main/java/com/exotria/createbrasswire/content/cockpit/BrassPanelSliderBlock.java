package com.exotria.createbrasswire.content.cockpit;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Full-block cockpit Brass Panel Slider with 5 visual track positions and direct-drag analog output.
 */
public class BrassPanelSliderBlock extends AbstractFullAnalogControlBlock {

    public BrassPanelSliderBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrassPanelSliderBlockEntity(pos, state);
    }
}
