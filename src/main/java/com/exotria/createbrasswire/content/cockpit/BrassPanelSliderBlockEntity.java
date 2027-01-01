package com.exotria.createbrasswire.content.cockpit;

import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Block entity for the full-block Brass Panel Slider (default {@code 0..100}, horizontal direct-drag).
 */
public class BrassPanelSliderBlockEntity extends AbstractFullAnalogControlBlockEntity {

    public BrassPanelSliderBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_PANEL_SLIDER.get(), pos, state, AnalogControlSpec.defaultSlider());
    }

    @Override
    protected String displayTypeName() {
        return "Brass Panel Slider";
    }

    @Override
    protected AnalogControlSpec defaultSpec() {
        return AnalogControlSpec.defaultSlider();
    }
}
