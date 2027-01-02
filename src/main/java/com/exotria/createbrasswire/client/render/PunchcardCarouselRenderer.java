package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlockEntity;
import com.exotria.createbrasswire.core.punchcard.PunchcardCarouselLogic;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Fallback {@link BlockEntityRenderer} for the Brass Punchcard Carousel drum when Flywheel
 * instancing is disabled.
 */
public final class PunchcardCarouselRenderer implements BlockEntityRenderer<BrassPunchcardCarouselBlockEntity> {

    private static final RandomSource RAND = RandomSource.create(91L);

    public PunchcardCarouselRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public int getViewDistance() {
        return 32;
    }

    @Override
    public void render(
            BrassPunchcardCarouselBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        BakedModel model = BrasswirePartialModels.PUNCHCARD_CAROUSEL_DRUM.get();
        if (model == null) {
            return;
        }
        double targetDeg = PunchcardCarouselLogic.drumTargetAngleDeg(be.getActiveIndex());
        BlockState state = be.getBlockState();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutout());

        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees((float) -targetDeg));
        poseStack.translate(-0.5, 0.0, -0.5);
        PoseStack.Pose pose = poseStack.last();
        for (BakedQuad quad : model.getQuads(state, null, RAND, ModelData.EMPTY, RenderType.cutout())) {
            consumer.putBulkData(pose, quad, 1.0f, 1.0f, 1.0f, 1.0f, packedLight, packedOverlay, true);
        }
        poseStack.popPose();
    }
}
