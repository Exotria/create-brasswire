package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.sensor.BrassGimbalAimerBlockEntity;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Procedural 3D BER for {@link BrassGimbalAimerBlockEntity}.
 *
 * <p>Draws the twin articulated brass pantograph struts connecting the static baseplate to the
 * offset ball-gimbal wrist, renders the slewing optical Ranger head when socketed, and fires
 * the volumetric Laser 2.0 beam straight out of the moving aperture with an expanded frustum AABB.
 */
public class BrassGimbalAimerRenderer implements BlockEntityRenderer<BrassGimbalAimerBlockEntity> {

    public BrassGimbalAimerRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(
            BrassGimbalAimerBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            int packedOverlay
    ) {
        Direction open = be.getOpenFace();
        Vec3 baseAnchor = new Vec3(
                0.5 - open.getStepX() * 0.36,
                0.5 - open.getStepY() * 0.36,
                0.5 - open.getStepZ() * 0.36
        );
        Vec3d off = be.getOffsetLocal();
        Vec3 headPos = new Vec3(0.5 + off.x(), 0.5 + off.y(), 0.5 + off.z());

        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());

        // Twin brass pantograph struts from baseplate to articulated wrist
        Vec3 perp = open.getAxis() == Direction.Axis.Y ? new Vec3(0.11, 0, 0) : new Vec3(0, 0.11, 0);
        drawStrut(vc, mat, baseAnchor.add(perp), headPos.add(perp.scale(0.5)), 0.032, 198, 154, 68, 255);
        drawStrut(vc, mat, baseAnchor.subtract(perp), headPos.subtract(perp.scale(0.5)), 0.032, 174, 132, 56, 255);

        // Ball-gimbal brass wrist joint
        drawCube(vc, mat, headPos, 0.095, 224, 184, 92, 255);

        // Socketed Ranger head barrel oriented along mount-local aim direction
        if (be.hasPayload()) {
            Vec3d aim = be.computeLocalAimDir();
            Vec3 dir = new Vec3(aim.x(), aim.y(), aim.z()).normalize();
            Vec3 lensFront = headPos.add(dir.scale(0.26));
            Vec3 backTail = headPos.subtract(dir.scale(0.14));
            drawStrut(vc, mat, backTail, lensFront, 0.115, 62, 68, 78, 255);
            drawStrut(vc, mat, headPos.add(dir.scale(0.14)), headPos.add(dir.scale(0.27)), 0.085, 208, 166, 76, 255);

            // Live colored Laser 2.0 beam straight out of the slewing lens!
            if (be.isLaserOn() && be.getBeamLength() > 0.05) {
                Vec3 beamEnd = lensFront.add(dir.scale(be.getBeamLength()));
                BrassRangerRenderer.drawLaserBeam(mat, buffers, lensFront, beamEnd, be.getLaserColorRgb(), be.isLastHit());
            }
        }
    }

    private static void drawStrut(
            VertexConsumer vc,
            Matrix4f mat,
            Vec3 p0,
            Vec3 p1,
            double halfThickness,
            int r, int g, int b, int a
    ) {
        Vec3 d = p1.subtract(p0);
        if (d.lengthSqr() < 1e-6) {
            return;
        }
        Vec3 dir = d.normalize();
        Vec3 ref = Math.abs(dir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 u = dir.cross(ref).normalize().scale(halfThickness);
        Vec3 v = dir.cross(u).normalize().scale(halfThickness);

        // 4 faces around rectangular brass strut
        quad(vc, mat, p0.add(u).add(v), p0.subtract(u).add(v), p1.subtract(u).add(v), p1.add(u).add(v), r, g, b, a);
        quad(vc, mat, p0.subtract(u).subtract(v), p0.add(u).subtract(v), p1.add(u).subtract(v), p1.subtract(u).subtract(v), r, g, b, a);
        quad(vc, mat, p0.add(u).subtract(v), p0.add(u).add(v), p1.add(u).add(v), p1.add(u).subtract(v), r - 18, g - 16, b - 10, a);
        quad(vc, mat, p0.subtract(u).add(v), p0.subtract(u).subtract(v), p1.subtract(u).subtract(v), p1.subtract(u).add(v), r - 18, g - 16, b - 10, a);
    }

    private static void drawCube(VertexConsumer vc, Matrix4f mat, Vec3 c, double r, int cr, int cg, int cb, int ca) {
        drawStrut(vc, mat, c.add(0, -r, 0), c.add(0, r, 0), r, cr, cg, cb, ca);
    }

    private static void quad(VertexConsumer vc, Matrix4f mat, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int r, int g, int bl, int al) {
        int rr = Math.max(0, Math.min(255, r));
        int gg = Math.max(0, Math.min(255, g));
        int bb = Math.max(0, Math.min(255, bl));
        vc.addVertex(mat, (float) a.x, (float) a.y, (float) a.z).setColor(rr, gg, bb, al);
        vc.addVertex(mat, (float) b.x, (float) b.y, (float) b.z).setColor(rr, gg, bb, al);
        vc.addVertex(mat, (float) c.x, (float) c.y, (float) c.z).setColor(rr, gg, bb, al);
        vc.addVertex(mat, (float) d.x, (float) d.y, (float) d.z).setColor(rr, gg, bb, al);

        vc.addVertex(mat, (float) d.x, (float) d.y, (float) d.z).setColor(rr, gg, bb, al);
        vc.addVertex(mat, (float) c.x, (float) c.y, (float) c.z).setColor(rr, gg, bb, al);
        vc.addVertex(mat, (float) b.x, (float) b.y, (float) b.z).setColor(rr, gg, bb, al);
        vc.addVertex(mat, (float) a.x, (float) a.y, (float) a.z).setColor(rr, gg, bb, al);
    }

    @Override
    public AABB getRenderBoundingBox(BrassGimbalAimerBlockEntity be) {
        double expand = be.isLaserOn() ? Math.max(2.0, be.getBeamLength()) + 2.0 : 2.0;
        return new AABB(be.getBlockPos()).inflate(expand);
    }

    @Override
    public boolean shouldRenderOffScreen(BrassGimbalAimerBlockEntity be) {
        return be.isLaserOn();
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
