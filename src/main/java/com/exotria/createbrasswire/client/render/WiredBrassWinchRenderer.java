package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.physics.WiredBrassWinchBlockEntity;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Renders the braided brass cable (or coiled elastic tether glow in {@code [Adv] Elastic} mode)
 * from {@link WiredBrassWinchBlockEntity} to its attached load with an expanded frustum AABB.
 */
public class WiredBrassWinchRenderer implements BlockEntityRenderer<WiredBrassWinchBlockEntity> {

    public WiredBrassWinchRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(
            WiredBrassWinchBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            int packedOverlay
    ) {
        if (!be.isAttached()) {
            return;
        }
        Vec3d off = be.getSyncedEndOffset();
        if (off.x() * off.x() + off.y() * off.y() + off.z() * off.z() < 0.01) {
            return;
        }
        Vec3 start = new Vec3(0.5, 0.5, 0.5);
        Vec3 end = new Vec3(0.5 + off.x(), 0.5 + off.y(), 0.5 + off.z());

        // Shift cable hue from warm brass -> glowing amber under high tension (or cyan-brass in Elastic mode)
        int rgb;
        if (be.isElasticMode()) {
            rgb = be.getLastTension() > 0.5 ? 0x64F5DC : 0x48C8E0;
        } else {
            rgb = be.getLastTension() > 0.5 ? 0xFFB838 : 0xD4A24C;
        }
        BrassRangerRenderer.drawLaserBeam(poseStack.last().pose(), buffers, start, end, rgb, true);
    }

    @Override
    public AABB getRenderBoundingBox(WiredBrassWinchBlockEntity be) {
        if (!be.isAttached()) {
            return new AABB(be.getBlockPos());
        }
        Vec3d off = be.getSyncedEndOffset();
        return new AABB(be.getBlockPos()).expandTowards(off.x(), off.y(), off.z()).inflate(1.0);
    }

    @Override
    public boolean shouldRenderOffScreen(WiredBrassWinchBlockEntity be) {
        return be.isAttached();
    }
}
