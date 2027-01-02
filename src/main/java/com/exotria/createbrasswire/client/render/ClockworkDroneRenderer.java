package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.drone.ClockworkDroneEntity;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.NoseAttachment;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Lightweight client renderer for {@link ClockworkDroneEntity}: draws a brass rotorcraft hub,
 * spinning dual rotor blades, and a distance-culled ({@code <= 28m}) floating
 * {@code WireScreen}/{@code WireTouchscreen} faceplate displaying live wired text &amp; button state.
 */
public class ClockworkDroneRenderer extends EntityRenderer<ClockworkDroneEntity> {

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public ClockworkDroneRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.3f;
    }

    @Override
    public ResourceLocation getTextureLocation(ClockworkDroneEntity entity) {
        return WHITE;
    }

    @Override
    public void render(ClockworkDroneEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);

        poseStack.pushPose();
        poseStack.translate(0.0, 0.28, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(-entityYaw));

        VertexConsumer lines = buffer.getBuffer(RenderType.lines());
        // Brass chassis wireframe box
        drawBoxLines(poseStack, lines, -0.26f, -0.14f, -0.26f, 0.26f, 0.14f, 0.26f, 0.85f, 0.65f, 0.26f, 1.0f);

        // Spinning rotor crossbar
        float spin = (entity.tickCount + partialTick) * 32.0f;
        poseStack.pushPose();
        poseStack.translate(0.0, 0.20, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(spin));
        drawLine(poseStack, lines, -0.42f, 0.0f, 0.0f, 0.42f, 0.0f, 0.0f, 0.96f, 0.82f, 0.42f, 1.0f);
        drawLine(poseStack, lines, 0.0f, 0.0f, -0.42f, 0.0f, 0.0f, 0.42f, 0.96f, 0.82f, 0.42f, 1.0f);
        poseStack.popPose();
        poseStack.popPose();

        // Mounted WireTouchscreen / WireScreen floating billboard (culled past 28m for 60+ FPS)
        double distSq = this.entityRenderDispatcher.distanceToSqr(entity);
        if (entity.getNoseAttachment() == NoseAttachment.TOUCHSCREEN
                && distSq <= ClockworkDroneLogic.FACEPLATE_CULL_DIST * ClockworkDroneLogic.FACEPLATE_CULL_DIST) {
            String line = entity.getDisplayText();
            if (line == null || line.isBlank()) {
                line = "[" + entity.getTouchState().label() + "] 100% WIRED";
            } else {
                line = line + " [" + entity.getTouchState().label() + "]";
            }
            poseStack.pushPose();
            poseStack.translate(0.0, 0.78, 0.0);
            poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
            poseStack.scale(0.018f, -0.018f, 0.018f);
            Font font = Minecraft.getInstance().font;
            float x = -font.width(line) / 2.0f;
            Matrix4f mat = poseStack.last().pose();
            font.drawInBatch(line, x, 0.0f, 0xFFFFD86B, false, mat, buffer, Font.DisplayMode.NORMAL, 0xAA161410, 0xF000F0);
            poseStack.popPose();
        }
    }

    private static void drawBoxLines(PoseStack ps, VertexConsumer vc,
                                     float x0, float y0, float z0, float x1, float y1, float z1,
                                     float r, float g, float b, float a) {
        drawLine(ps, vc, x0, y0, z0, x1, y0, z0, r, g, b, a);
        drawLine(ps, vc, x1, y0, z0, x1, y0, z1, r, g, b, a);
        drawLine(ps, vc, x1, y0, z1, x0, y0, z1, r, g, b, a);
        drawLine(ps, vc, x0, y0, z1, x0, y0, z0, r, g, b, a);

        drawLine(ps, vc, x0, y1, z0, x1, y1, z0, r, g, b, a);
        drawLine(ps, vc, x1, y1, z0, x1, y1, z1, r, g, b, a);
        drawLine(ps, vc, x1, y1, z1, x0, y1, z1, r, g, b, a);
        drawLine(ps, vc, x0, y1, z1, x0, y1, z0, r, g, b, a);

        drawLine(ps, vc, x0, y0, z0, x0, y1, z0, r, g, b, a);
        drawLine(ps, vc, x1, y0, z0, x1, y1, z0, r, g, b, a);
        drawLine(ps, vc, x1, y0, z1, x1, y1, z1, r, g, b, a);
        drawLine(ps, vc, x0, y0, z1, x0, y1, z1, r, g, b, a);
    }

    private static void drawLine(PoseStack ps, VertexConsumer vc,
                                 float x0, float y0, float z0, float x1, float y1, float z1,
                                 float r, float g, float b, float a) {
        PoseStack.Pose pose = ps.last();
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setNormal(pose, 0.0f, 1.0f, 0.0f);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(pose, 0.0f, 1.0f, 0.0f);
    }
}
