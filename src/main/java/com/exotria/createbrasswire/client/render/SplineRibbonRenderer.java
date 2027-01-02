package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.ChipSlotModule;
import com.exotria.createbrasswire.content.gate.module.SplineTrackSlotModule;
import com.exotria.createbrasswire.core.spline.SplineTrackData;
import com.exotria.createbrasswire.core.spline.SplineTrackMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Optional client-side 3D spline guide-ribbon renderer for {@link SplineTrackSlotModule}
 * ({@code ShowRibbon} pin or default toggle).
 *
 * <p>Distance-culled at {@value #MAX_RENDER_DIST} blocks, capped at {@value #MAX_RIBBONS_PER_FRAME}
 * ribbons per frame, Sable-sublevel aware via {@link SableHelper#projectToGlobal}, and incurs zero
 * server TPS cost when {@code T} is static.
 */
public final class SplineRibbonRenderer {

    private static final double MAX_RENDER_DIST = 48.0;
    private static final int MAX_RIBBONS_PER_FRAME = 32;

    private SplineRibbonRenderer() {}

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }

        Vec3 camPos = event.getCamera().getPosition();
        List<BlockPos> nodes = ClientWireRegistry.getNodesNearGlobal(level, camPos, MAX_RENDER_DIST);
        if (nodes.isEmpty()) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        int rendered = 0;
        boolean pushed = false;

        for (BlockPos pos : nodes) {
            if (rendered >= MAX_RIBBONS_PER_FRAME) {
                break;
            }
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof WireGateBlockEntity gateBe)) {
                continue;
            }
            for (int s = 0; s < ChipGridGeometry.MAX_SLOTS && rendered < MAX_RIBBONS_PER_FRAME; s++) {
                if (!gateBe.isSlotOccupied(s)) {
                    continue;
                }
                ChipSlotModule mod = gateBe.getSlot(s).getModule();
                if (!(mod instanceof SplineTrackSlotModule spline) || !spline.isRibbonVisible()) {
                    continue;
                }
                if (!pushed) {
                    poseStack.pushPose();
                    poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
                    pushed = true;
                }
                drawSplineTrack(level, pos, camPos, poseStack, buffers, spline);
                rendered++;
            }
        }

        if (pushed) {
            buffers.endBatch();
            poseStack.popPose();
        }
    }

    private static void drawSplineTrack(
            ClientLevel level,
            BlockPos hostPos,
            Vec3 camPos,
            PoseStack poseStack,
            MultiBufferSource buffers,
            SplineTrackSlotModule spline
    ) {
        SplineTrackData data = spline.getData();
        List<Vec3d> localPoly = SplineTrackMath.samplePolyline(
                data,
                10,
                spline.getEffectiveTension(),
                spline.isEffectiveClosedLoop()
        );
        if (localPoly.size() < 2) {
            return;
        }

        Vec3[] worldPts = new Vec3[localPoly.size()];
        for (int i = 0; i < localPoly.size(); i++) {
            worldPts[i] = toWorld(level, hostPos, localPoly.get(i));
        }

        Matrix4f mat = poseStack.last().pose();
        int rgb = data.ribbonColorRgb();
        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;
        float halfW = data.ribbonWidth() * 0.5f;

        switch (data.ribbonStyle()) {
            case PHOSPHOR_LASER -> {
                // Soft outer halo + crisp bright core
                drawRibbonStrip(buffers, mat, camPos, worldPts, halfW * 1.45f, r, g, b, 90);
                drawRibbonStrip(buffers, mat, camPos, worldPts, halfW * 0.55f,
                        Math.min(255, r + 60), Math.min(255, g + 60), Math.min(255, b + 60), 235);
            }
            case GLOWING_RIBBON -> drawRibbonStrip(buffers, mat, camPos, worldPts, halfW * 1.8f, r, g, b, 175);
            case DOTTED_TRAJECTORY -> {
                for (int i = 0; i < worldPts.length; i += 2) {
                    drawBillboardMarker(buffers, mat, camPos, worldPts[i], Math.max(0.04f, halfW * 0.9f), r, g, b, 225);
                }
            }
            case BRASS_GUIDE_RAIL -> {
                // Warm brass twin guide rail with bright accent core
                drawRibbonStrip(buffers, mat, camPos, worldPts, halfW * 1.15f, 198, 154, 72, 225);
                drawRibbonStrip(buffers, mat, camPos, worldPts, halfW * 0.35f, r, g, b, 220);
            }
        }

        // Waypoint gold pips
        for (Vec3d wp : data.waypoints()) {
            drawBillboardMarker(buffers, mat, camPos, toWorld(level, hostPos, wp), 0.065f, 244, 206, 102, 235);
        }

        // Active T operating cursor dot (bright emerald)
        Vec3 activeWorld = toWorld(level, hostPos, spline.getLastLocalOffset());
        drawBillboardMarker(buffers, mat, camPos, activeWorld, 0.11f, 96, 250, 154, 255);
    }

    private static Vec3 toWorld(ClientLevel level, BlockPos hostPos, Vec3d localOffset) {
        Vec3 local = new Vec3(
                hostPos.getX() + 0.5 + localOffset.x(),
                hostPos.getY() + 0.5 + localOffset.y(),
                hostPos.getZ() + 0.5 + localOffset.z()
        );
        return SableHelper.projectToGlobal(level, local);
    }

    private static void drawRibbonStrip(
            MultiBufferSource buffers,
            Matrix4f mat,
            Vec3 camPos,
            Vec3[] pts,
            float halfWidth,
            int r,
            int g,
            int b,
            int a
    ) {
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        for (int i = 0; i < pts.length - 1; i++) {
            Vec3 p0 = pts[i];
            Vec3 p1 = pts[i + 1];
            Vec3 dir = p1.subtract(p0);
            if (dir.lengthSqr() < 1e-8) {
                continue;
            }
            Vec3 mid = p0.add(p1).scale(0.5);
            Vec3 toCam = camPos.subtract(mid);
            Vec3 side = dir.cross(toCam);
            if (side.lengthSqr() < 1e-8) {
                side = new Vec3(0.0, 1.0, 0.0);
            }
            side = side.normalize().scale(halfWidth);

            Vec3 a0 = p0.subtract(side);
            Vec3 a1 = p0.add(side);
            Vec3 b1 = p1.add(side);
            Vec3 b0 = p1.subtract(side);

            vc.addVertex(mat, (float) a0.x, (float) a0.y, (float) a0.z).setColor(r, g, b, a);
            vc.addVertex(mat, (float) a1.x, (float) a1.y, (float) a1.z).setColor(r, g, b, a);
            vc.addVertex(mat, (float) b1.x, (float) b1.y, (float) b1.z).setColor(r, g, b, a);
            vc.addVertex(mat, (float) b0.x, (float) b0.y, (float) b0.z).setColor(r, g, b, a);
        }
    }

    private static void drawBillboardMarker(
            MultiBufferSource buffers,
            Matrix4f mat,
            Vec3 camPos,
            Vec3 center,
            float radius,
            int r,
            int g,
            int b,
            int a
    ) {
        Vec3 look = camPos.subtract(center);
        if (look.lengthSqr() < 1e-8) {
            look = new Vec3(0.0, 0.0, 1.0);
        } else {
            look = look.normalize();
        }
        Vec3 upRef = Math.abs(look.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 right = look.cross(upRef).normalize().scale(radius);
        Vec3 up = right.cross(look).normalize().scale(radius);

        Vec3 v0 = center.subtract(right).subtract(up);
        Vec3 v1 = center.add(right).subtract(up);
        Vec3 v2 = center.add(right).add(up);
        Vec3 v3 = center.subtract(right).add(up);

        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        vc.addVertex(mat, (float) v0.x, (float) v0.y, (float) v0.z).setColor(r, g, b, a);
        vc.addVertex(mat, (float) v1.x, (float) v1.y, (float) v1.z).setColor(r, g, b, a);
        vc.addVertex(mat, (float) v2.x, (float) v2.y, (float) v2.z).setColor(r, g, b, a);
        vc.addVertex(mat, (float) v3.x, (float) v3.y, (float) v3.z).setColor(r, g, b, a);
    }
}
