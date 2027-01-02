package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.physics.PhaseBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Chunk-baked {@link BakedModelWrapper} for {@code Phase / Fading Block}.
 *
 * <p>When {@code Solid == true} and a static {@code mimicState} is assigned, delegates chunk-baked quads
 * directly to the mimicked block's {@link BakedModel} with zero BER overhead. When faded ({@code Solid == false})
 * or unmimicked, delegates cleanly to the base translucent/solid Brasswire phase model.
 */
public final class PhaseBlockBakedModel extends BakedModelWrapper<BakedModel> {

    private static final ChunkRenderTypeSet MIMIC_TYPES = ChunkRenderTypeSet.of(
            RenderType.solid(),
            RenderType.cutoutMipped(),
            RenderType.cutout(),
            RenderType.translucent()
    );

    public PhaseBlockBakedModel(BakedModel originalModel) {
        super(originalModel);
    }

    @Override
    public List<BakedQuad> getQuads(
            @Nullable BlockState state,
            @Nullable Direction side,
            RandomSource rand,
            ModelData extraData,
            @Nullable RenderType renderType
    ) {
        Boolean solid = extraData.get(PhaseBlockEntity.SOLID_PROP);
        BlockState mimic = extraData.get(PhaseBlockEntity.MIMIC_STATE_PROP);
        if ((solid == null || solid) && mimic != null) {
            BakedModel mimicModel = Minecraft.getInstance().getBlockRenderer().getBlockModel(mimic);
            if (mimicModel != null && mimicModel != this) {
                if (renderType == null || mimicModel.getRenderTypes(mimic, rand, ModelData.EMPTY).contains(renderType)) {
                    return mimicModel.getQuads(mimic, side, rand, ModelData.EMPTY, renderType);
                }
                return List.of();
            }
        }
        return super.getQuads(state, side, rand, extraData, renderType);
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        Boolean solid = data.get(PhaseBlockEntity.SOLID_PROP);
        BlockState mimic = data.get(PhaseBlockEntity.MIMIC_STATE_PROP);
        if ((solid == null || solid) && mimic != null) {
            return MIMIC_TYPES;
        }
        return super.getRenderTypes(state, rand, data);
    }
}
