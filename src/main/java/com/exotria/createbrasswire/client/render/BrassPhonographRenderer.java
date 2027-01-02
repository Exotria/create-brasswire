package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.phonograph.BrassPhonographBlock;
import com.exotria.createbrasswire.content.phonograph.BrassPhonographBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

/**
 * Procedural BER for the {@code Brass Phonograph / Record Lathe}, rendering the spinning vinyl
 * platter (with preserved colored center label) and the pivoted brass tonearm needle tracking
 * radially from outer rim to inner label with {@code Progress (0.0 -> 1.0)}.
 */
public class BrassPhonographRenderer implements BlockEntityRenderer<BrassPhonographBlockEntity> {

    public BrassPhonographRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(
            BrassPhonographBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            int packedOverlay
    ) {
        Direction facing = be.getBlockState().hasProperty(BrassPhonographBlock.FACING)
                ? be.getBlockState().getValue(BrassPhonographBlock.FACING)
                : Direction.NORTH;

        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        float rotY = switch (facing) {
            case SOUTH -> 180.0f;
            case WEST -> 90.0f;
            case EAST -> -90.0f;
            default -> 0.0f;
        };
        poseStack.mulPose(Axis.YP.rotationDegrees(rotY));

        long gameTime = be.getLevel() != null ? be.getLevel().getGameTime() : 0L;
        boolean spinning = be.isPlaying() || be.isRecording();
        float spinDeg = spinning
                ? (float) (((gameTime + partialTick) * 6.0 * be.getSpeedInput()) % 360.0)
                : 0.0f;

        // 1. Platter & Vinyl Disc (centered slightly left-front to leave room for the tonearm pivot)
        poseStack.pushPose();
        poseStack.translate(-0.04, 7.25 / 16.0, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(-spinDeg));

        Matrix4f platterMat = poseStack.last().pose();
        if (be.hasDisc()) {
            // Black grooved vinyl disc
            drawFlatOctagon(buffers, platterMat, 0.0f, 0.34f, 24, 26, 30, 255);
            // Subtle inner groove ring highlight
            drawFlatOctagon(buffers, platterMat, 0.002f, 0.25f, 36, 40, 46, 255);
            // Colored center label
            int rgb = be.getLabelColorRgb();
            drawFlatOctagon(buffers, platterMat, 0.004f, 0.125f,
                    (rgb >>> 16) & 0xFF, (rgb >>> 8) & 0xFF, rgb & 0xFF, 255);
            // Spin-indicator index notch on label so rotation is unmistakably readable
            drawQuadXZ(buffers, platterMat, -0.015f, 0.05f, 0.015f, 0.11f, 0.006f, 245, 224, 152, 255);
        } else {
            // Empty brushed brass turntable platter mat
            drawFlatOctagon(buffers, platterMat, 0.0f, 0.33f, 64, 58, 48, 255);
        }
        // Center brass spindle pin
        drawFlatOctagon(buffers, platterMat, 0.012f, 0.025f, 232, 194, 102, 255);
        poseStack.popPose();

        // 2. Pivoted Brass Tonearm tracking radially across the record with Progress (0..1)
        poseStack.pushPose();
        poseStack.translate(0.32, 7.8 / 16.0, -0.28);
        float armAngleDeg;
        if (!be.hasDisc()) {
            armAngleDeg = -46.0f; // Parked on rest post
        } else {
            // Sweeps cleanly from outer rim (-26 deg) to inner groove (+4 deg)
            armAngleDeg = -26.0f + (float) (be.getProgress() * 30.0);
        }
        poseStack.mulPose(Axis.YP.rotationDegrees(armAngleDeg));

        Matrix4f armMat = poseStack.last().pose();
        // Pivot turret base
        drawFlatOctagon(buffers, armMat, 0.01f, 0.055f, 198, 158, 72, 255);
        // Brass tonearm tube extending toward vinyl groove
        drawQuadXZ(buffers, armMat, -0.016f, 0.0f, 0.016f, 0.44f, 0.02f, 228, 188, 96, 255);
        // Cartridge head + stylus indicator (crimson while cutting/recording, cyan while playing, gold idle)
        int hr = be.isRecording() ? 245 : (be.isPlaying() ? 76 : 210);
        int hg = be.isRecording() ? 72 : (be.isPlaying() ? 236 : 172);
        int hb = be.isRecording() ? 72 : (be.isPlaying() ? 210 : 88);
        drawQuadXZ(buffers, armMat, -0.032f, 0.40f, 0.032f, 0.49f, 0.024f, hr, hg, hb, 255);
        poseStack.popPose();

        poseStack.popPose();
    }

    private static void drawFlatOctagon(
            MultiBufferSource buffers,
            Matrix4f mat,
            float y,
            float radius,
            int r,
            int g,
            int b,
            int a
    ) {
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        final int segs = 12;
        for (int i = 0; i < segs; i++) {
            double a0 = (i * Math.PI * 2.0) / segs;
            double a1 = ((i + 1) * Math.PI * 2.0) / segs;
            float x0 = (float) (Math.cos(a0) * radius);
            float z0 = (float) (Math.sin(a0) * radius);
            float x1 = (float) (Math.cos(a1) * radius);
            float z1 = (float) (Math.sin(a1) * radius);
            // Emit quad fan wedge (center -> p1 -> p0 -> center) facing +Y
            vc.addVertex(mat, 0.0f, y, 0.0f).setColor(r, g, b, a);
            vc.addVertex(mat, x1, y, z1).setColor(r, g, b, a);
            vc.addVertex(mat, x0, y, z0).setColor(r, g, b, a);
            vc.addVertex(mat, 0.0f, y, 0.0f).setColor(r, g, b, a);
        }
    }

    private static void drawQuadXZ(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x0,
            float z0,
            float x1,
            float z1,
            float y,
            int r,
            int g,
            int b,
            int a
    ) {
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        vc.addVertex(mat, x0, y, z0).setColor(r, g, b, a);
        vc.addVertex(mat, x0, y, z1).setColor(r, g, b, a);
        vc.addVertex(mat, x1, y, z1).setColor(r, g, b, a);
        vc.addVertex(mat, x1, y, z0).setColor(r, g, b, a);
    }
}
