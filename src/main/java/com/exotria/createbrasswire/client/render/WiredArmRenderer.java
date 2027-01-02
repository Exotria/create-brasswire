package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.arm.WiredArticulatedArmBlockEntity;
import com.exotria.createbrasswire.core.arm.WiredArmLogic;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.IkJoints;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/**
 * 60 FPS client-side 2-segment IK arm renderer for {@link WiredArticulatedArmBlockEntity}.
 * Overrides {@link #getRenderBoundingBox} so extended arms never clip out of view.
 */
public class WiredArmRenderer implements BlockEntityRenderer<WiredArticulatedArmBlockEntity> {

    public WiredArmRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public AABB getRenderBoundingBox(WiredArticulatedArmBlockEntity be) {
        BlockPos p = be.getBlockPos();
        return new AABB(p.getX() - 9, p.getY() - 9, p.getZ() - 9,
                p.getX() + 10, p.getY() + 10, p.getZ() + 10);
    }

    @Override
    public void render(
            WiredArticulatedArmBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        double maxReach = WiredArmLogic.maxReach(be.isHighSpeed());
        IkJoints ik = WiredArmLogic.solveIk(be.getActualOffset(), maxReach);

        poseStack.pushPose();
        poseStack.translate(0.5, 0.5, 0.5);
        VertexConsumer vc = bufferSource.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();

        Vec3d s = ik.shoulderPos();
        Vec3d e = ik.elbowPos();
        Vec3d t = ik.tipPos();

        // Upper brass boom & lower forearm truss
        line(vc, pose, s, e, 0.90f, 0.72f, 0.28f, 1.0f);
        line(vc, pose, e, t, 0.80f, 0.62f, 0.24f, 1.0f);

        // Claw crosshair at tip (amber when holding, cyan when open)
        boolean holding = be.isHoldingAnything();
        float cr = holding ? 0.98f : 0.35f;
        float cg = holding ? 0.68f : 0.92f;
        float cb = holding ? 0.22f : 0.84f;
        line(vc, pose, new Vec3d(t.x() - 0.14, t.y(), t.z()), new Vec3d(t.x() + 0.14, t.y(), t.z()), cr, cg, cb, 1.0f);
        line(vc, pose, new Vec3d(t.x(), t.y() - 0.14, t.z()), new Vec3d(t.x(), t.y() + 0.14, t.z()), cr, cg, cb, 1.0f);
        line(vc, pose, new Vec3d(t.x(), t.y(), t.z() - 0.14), new Vec3d(t.x(), t.y(), t.z() + 0.14), cr, cg, cb, 1.0f);

        poseStack.popPose();
    }

    private static void line(
            VertexConsumer vc, PoseStack.Pose pose,
            Vec3d a, Vec3d b,
            float r, float g, float bl, float al
    ) {
        float dx = (float) (b.x() - a.x());
        float dy = (float) (b.y() - a.y());
        float dz = (float) (b.z() - a.z());
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-5f ? dx / len : 0f;
        float ny = len > 1e-5f ? dy / len : 1f;
        float nz = len > 1e-5f ? dz / len : 0f;
        vc.addVertex(pose.pose(), (float) a.x(), (float) a.y(), (float) a.z()).setColor(r, g, bl, al).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose.pose(), (float) b.x(), (float) b.y(), (float) b.z()).setColor(r, g, bl, al).setNormal(pose, nx, ny, nz);
    }
}
