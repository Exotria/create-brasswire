package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.sensor.BrassRangerBlock;
import com.exotria.createbrasswire.content.sensor.BrassRangerBlockEntity;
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
 * Renders the crisp volumetric Laser 2.0 beam (bright core + soft colored halo + impact dot)
 * emitted by {@link BrassRangerBlockEntity}. Overrides {@link #getRenderBoundingBox} so long
 * beams up to 128 blocks never vanish from frustum culling.
 */
public class BrassRangerRenderer implements BlockEntityRenderer<BrassRangerBlockEntity> {

    public BrassRangerRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(
            BrassRangerBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            int packedOverlay
    ) {
        if (!be.isLaserOn()) {
            return;
        }
        double len = be.getBeamLength();
        if (len <= 0.05) {
            return;
        }
        Direction facing = be.getBlockState().hasProperty(BrassRangerBlock.FACING)
                ? be.getBlockState().getValue(BrassRangerBlock.FACING)
                : Direction.NORTH;

        Vec3 dir = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Vec3 start = new Vec3(0.5, 0.5, 0.5).add(dir.scale(0.42));
        Vec3 end = start.add(dir.scale(len));

        drawLaserBeam(poseStack.last().pose(), buffers, start, end, be.getLaserColorRgb(), be.isLastHit());
    }

    /** Shared volumetric laser beam drawer reused by both {@code BrassRanger} and {@code BrassGimbalAimer}. */
    public static void drawLaserBeam(
            Matrix4f mat,
            MultiBufferSource buffers,
            Vec3 start,
            Vec3 end,
            int rgb,
            boolean drawImpactDot
    ) {
        Vec3 delta = end.subtract(start);
        if (delta.lengthSqr() < 1e-6) {
            return;
        }
        Vec3 dir = delta.normalize();
        Vec3 ref = Math.abs(dir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 u = dir.cross(ref).normalize();
        Vec3 v = dir.cross(u).normalize();

        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;

        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        // Outer soft halo (2 orthogonal cross-planes)
        drawBeamPlane(vc, mat, start, end, u.scale(0.036), r, g, b, 95);
        drawBeamPlane(vc, mat, start, end, v.scale(0.036), r, g, b, 95);
        // Inner hot bright core
        int cr = Math.min(255, r + 90);
        int cg = Math.min(255, g + 90);
        int cb = Math.min(255, b + 90);
        drawBeamPlane(vc, mat, start, end, u.scale(0.013), cr, cg, cb, 235);
        drawBeamPlane(vc, mat, start, end, v.scale(0.013), cr, cg, cb, 235);

        if (drawImpactDot) {
            // Crisp impact dot diamond at hit point
            Vec3 dotU = u.scale(0.055);
            Vec3 dotV = v.scale(0.055);
            Vec3 p = end.subtract(dir.scale(0.02));
            drawQuadBothSides(vc, mat, p.subtract(dotU).subtract(dotV), p.add(dotU).subtract(dotV),
                    p.add(dotU).add(dotV), p.subtract(dotU).add(dotV), cr, cg, cb, 240);
        }
    }

    private static void drawBeamPlane(
            VertexConsumer vc,
            Matrix4f mat,
            Vec3 p0,
            Vec3 p1,
            Vec3 halfSide,
            int r,
            int g,
            int b,
            int a
    ) {
        Vec3 a0 = p0.subtract(halfSide);
        Vec3 a1 = p0.add(halfSide);
        Vec3 b1 = p1.add(halfSide);
        Vec3 b0 = p1.subtract(halfSide);
        drawQuadBothSides(vc, mat, a0, a1, b1, b0, r, g, b, a);
    }

    private static void drawQuadBothSides(
            VertexConsumer vc,
            Matrix4f mat,
            Vec3 a,
            Vec3 b,
            Vec3 c,
            Vec3 d,
            int r,
            int g,
            int bl,
            int al
    ) {
        vc.addVertex(mat, (float) a.x, (float) a.y, (float) a.z).setColor(r, g, bl, al);
        vc.addVertex(mat, (float) b.x, (float) b.y, (float) b.z).setColor(r, g, bl, al);
        vc.addVertex(mat, (float) c.x, (float) c.y, (float) c.z).setColor(r, g, bl, al);
        vc.addVertex(mat, (float) d.x, (float) d.y, (float) d.z).setColor(r, g, bl, al);

        vc.addVertex(mat, (float) d.x, (float) d.y, (float) d.z).setColor(r, g, bl, al);
        vc.addVertex(mat, (float) c.x, (float) c.y, (float) c.z).setColor(r, g, bl, al);
        vc.addVertex(mat, (float) b.x, (float) b.y, (float) b.z).setColor(r, g, bl, al);
        vc.addVertex(mat, (float) a.x, (float) a.y, (float) a.z).setColor(r, g, bl, al);
    }

    @Override
    public AABB getRenderBoundingBox(BrassRangerBlockEntity be) {
        Direction facing = be.getBlockState().hasProperty(BrassRangerBlock.FACING)
                ? be.getBlockState().getValue(BrassRangerBlock.FACING)
                : Direction.NORTH;
        double len = Math.max(1.0, be.getBeamLength()) + 1.0;
        AABB base = new AABB(be.getBlockPos());
        return base.expandTowards(facing.getStepX() * len, facing.getStepY() * len, facing.getStepZ() * len);
    }

    @Override
    public boolean shouldRenderOffScreen(BrassRangerBlockEntity be) {
        return be.isLaserOn();
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
