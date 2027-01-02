package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.create.HarmonicDynamoBlock;
import com.exotria.createbrasswire.content.create.HarmonicDynamoBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Fallback {@link KineticBlockEntityRenderer} for the Harmonic Dynamo when Flywheel instancing is
 * disabled (shaderpacks or software OpenGL).
 */
public final class HarmonicDynamoRenderer extends KineticBlockEntityRenderer<HarmonicDynamoBlockEntity> {

    private static final RandomSource RAND = RandomSource.create(73L);

    public HarmonicDynamoRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(
            HarmonicDynamoBlockEntity be,
            float partialTicks,
            PoseStack ms,
            MultiBufferSource buffer,
            int light,
            int overlay
    ) {
        BlockState state = be.getBlockState();
        Direction facing = state.hasProperty(HarmonicDynamoBlock.HORIZONTAL_FACING)
                ? state.getValue(HarmonicDynamoBlock.HORIZONTAL_FACING)
                : Direction.NORTH;

        // Spinning copper rotor + rear input shaft
        SuperByteBuffer rotor = CachedBuffers.partialFacing(BrasswirePartialModels.HARMONIC_DYNAMO_ROTOR, state, facing);
        standardKineticRotationTransform(rotor, be, light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutoutMipped()));

        // Front analog field needle
        BakedModel needleModel = BrasswirePartialModels.HARMONIC_DYNAMO_NEEDLE.get();
        if (needleModel != null) {
            int rgb = HarmonicDynamoVisual.needleColorRgb(state, be.isPureFieldSynced(), be.getSyncedFieldStrength());
            float r = ((rgb >> 16) & 0xFF) / 255.0f;
            float g = ((rgb >> 8) & 0xFF) / 255.0f;
            float b = (rgb & 0xFF) / 255.0f;
            VertexConsumer consumer = buffer.getBuffer(RenderType.cutout());

            ms.pushPose();
            HarmonicDynamoVisual.applyNeedleTransform(ms, state, be.getNeedleNormalized());
            PoseStack.Pose pose = ms.last();
            for (BakedQuad quad : needleModel.getQuads(state, null, RAND, ModelData.EMPTY, RenderType.cutout())) {
                consumer.putBulkData(pose, quad, r, g, b, 1.0f, LightTexture.FULL_BRIGHT, overlay, true);
            }
            ms.popPose();
        }
    }
}
