package com.exotria.createbrasswire.content.cockpit;

import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Block entity for the full-block Brass Throttle Lever (default {@code 0..100}, vertical direct-drag).
 */
public class BrassThrottleLeverBlockEntity extends AbstractFullAnalogControlBlockEntity {

    public BrassThrottleLeverBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_THROTTLE_LEVER.get(), pos, state, AnalogControlSpec.defaultLever());
    }

    @Override
    protected String displayTypeName() {
        return "Brass Throttle Lever";
    }

    @Override
    protected AnalogControlSpec defaultSpec() {
        return AnalogControlSpec.defaultLever();
    }
}
