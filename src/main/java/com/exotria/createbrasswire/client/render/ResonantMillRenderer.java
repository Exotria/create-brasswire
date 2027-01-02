package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.create.ResonantMillBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Fallback {@link KineticBlockEntityRenderer} for the Resonant Mill's rotating runner cog when
 * Flywheel instancing is disabled.
 */
public final class ResonantMillRenderer extends KineticBlockEntityRenderer<ResonantMillBlockEntity> {

    public ResonantMillRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected SuperByteBuffer getRotatedModel(ResonantMillBlockEntity be, BlockState state) {
        return CachedBuffers.partial(BrasswirePartialModels.RESONANT_MILL_COG, state);
    }
}
