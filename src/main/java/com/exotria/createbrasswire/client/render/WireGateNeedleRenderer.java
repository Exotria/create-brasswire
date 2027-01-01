package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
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
 * Lightweight fallback {@link BlockEntityRenderer} for the PID Live Physical Error Needle.
 *
 * <p>Automatically skipped whenever Flywheel instancing is active ({@code skipVanillaRender(be -> true)}),
 * ensuring the needle still renders identically under shaderpacks or software OpenGL fallbacks while
 * exiting in nanoseconds for gate blocks with no PID chips.
 */
public final class WireGateNeedleRenderer implements BlockEntityRenderer<WireGateBlockEntity> {

    private static final RandomSource RAND = RandomSource.create(42L);

    public WireGateNeedleRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public int getViewDistance() {
        return 32;
    }

    @Override
    public void render(
            WireGateBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        boolean anyPid = false;
        for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
            if (be.getSlot(s).isPidGate()) {
                anyPid = true;
                break;
            }
        }
        if (!anyPid) {
            return;
        }

        BakedModel model = BrasswirePartialModels.PID_ERROR_NEEDLE.get();
        if (model == null) {
            return;
        }

        BlockState state = be.getBlockState();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutout());
        for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
            WireGateBlockEntity.ChipSlot cs = be.getSlot(s);
            if (!cs.isPidGate()) {
                continue;
            }
            float needle = (float) cs.getPidNeedleNormalized();
            int rgb = PidNeedleVisual.needleColorRgb(needle, cs.isPidSaturated());
            float r = ((rgb >> 16) & 0xFF) / 255.0f;
            float g = ((rgb >> 8) & 0xFF) / 255.0f;
            float b = (rgb & 0xFF) / 255.0f;

            poseStack.pushPose();
            PidNeedleVisual.applySlotNeedleTransform(poseStack, state, s, needle);
            PoseStack.Pose pose = poseStack.last();
            for (BakedQuad quad : model.getQuads(state, null, RAND, ModelData.EMPTY, RenderType.cutout())) {
                consumer.putBulkData(pose, quad, r, g, b, 1.0f, LightTexture.FULL_BRIGHT, packedOverlay, true);
            }
            poseStack.popPose();
        }
    }
}
