package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.holo.HoloProjectorBlockEntity;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic.HoloMode;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic.PrimitiveShape;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic.TopoGrid;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * 100% client-side 60 FPS renderer for Priority 5A {@code Brass Hologram Emitter} &amp;
 * {@code Topographic Holo-Table} ({@link HoloProjectorBlockEntity}).
 *
 * <p>Overrides {@link #getRenderBoundingBox} so displaced SplineTrack holograms and wide
 * topographic relief tables never pop out during frustum culling.
 */
public class HoloProjectorRenderer implements BlockEntityRenderer<HoloProjectorBlockEntity> {

    private static final int TOPO_GRID_N = 9;
    private static final double TOPO_HALF_W = 0.85;
    private static final double TOPO_RELIEF_H = 0.65;

    public HoloProjectorRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public AABB getRenderBoundingBox(HoloProjectorBlockEntity be) {
        BlockPos p = be.getBlockPos();
        return new AABB(p.getX() - 16, p.getY() - 16, p.getZ() - 16,
                p.getX() + 17, p.getY() + 17, p.getZ() + 17);
    }

    @Override
    public void render(
            HoloProjectorBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        if (!be.isHoloActive() || be.getLevel() == null) {
            return;
        }
        int rgb = be.getColorRgb();
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;

        HoloMode mode = be.getEffectiveMode();
        Vec3d off = be.getOffset();

        poseStack.pushPose();
        poseStack.translate(0.5 + off.x(), 0.5 + off.y(), 0.5 + off.z());

        switch (mode) {
            case BILLBOARD_TEXT -> renderBillboardText(be, poseStack, bufferSource, rgb);
            case TOPO_TABLE -> renderTopoTable(be, poseStack, bufferSource, r, g, b, false);
            case FLIGHT_PLAYBACK -> renderTopoTable(be, poseStack, bufferSource, r, g, b, true);
            default -> renderPrimitive(be, partialTick, poseStack, bufferSource, r, g, b);
        }

        poseStack.popPose();
    }

    private void renderBillboardText(
            HoloProjectorBlockEntity be,
            PoseStack ps,
            MultiBufferSource buffers,
            int rgb
    ) {
        String text = be.getText();
        if (text.isEmpty()) {
            text = "HOLOGRAM";
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;

        ps.pushPose();
        if (be.isFaceCamera()) {
            ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        } else {
            ps.mulPose(Axis.YP.rotationDegrees((float) be.getYawDeg()));
            ps.mulPose(Axis.XP.rotationDegrees((float) be.getPitchDeg()));
        }
        float s = (float) (0.025 * be.getScale());
        ps.scale(-s, -s, s);
        float halfW = -font.width(text) / 2.0f;
        font.drawInBatch(text, halfW, -4.0f, 0xFF000000 | rgb, false,
                ps.last().pose(), buffers, Font.DisplayMode.NORMAL, 0x70101418, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }

    private void renderPrimitive(
            HoloProjectorBlockEntity be,
            float partialTick,
            PoseStack ps,
            MultiBufferSource buffers,
            float r,
            float g,
            float b
    ) {
        ps.pushPose();
        float gentleSpin = (be.getLevel().getGameTime() + partialTick) * 1.2f;
        ps.mulPose(Axis.YP.rotationDegrees((float) be.getYawDeg() + gentleSpin));
        ps.mulPose(Axis.XP.rotationDegrees((float) be.getPitchDeg()));
        float s = (float) (0.45 * be.getScale());
        ps.scale(s, s, s);

        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = ps.last();
        PrimitiveShape shape = be.getShape();
        switch (shape) {
            case OCTAHEDRON -> drawOctahedron(vc, pose, r, g, b);
            case PYRAMID -> drawPyramid(vc, pose, r, g, b);
            case RING -> drawRing(vc, pose, r, g, b, 24);
            case AXES -> {
                line(vc, pose, 0, 0, 0, 1, 0, 0, 1f, 0.3f, 0.3f, 1f);
                line(vc, pose, 0, 0, 0, 0, 1, 0, 0.3f, 1f, 0.3f, 1f);
                line(vc, pose, 0, 0, 0, 0, 0, 1, 0.3f, 0.6f, 1f, 1f);
            }
            default -> drawCube(vc, pose, r, g, b);
        }
        ps.popPose();
    }

    private void renderTopoTable(
            HoloProjectorBlockEntity be,
            PoseStack ps,
            MultiBufferSource buffers,
            float r,
            float g,
            float b,
            boolean drawFlightTrack
    ) {
        Level level = be.getLevel();
        if (level == null) return;

        double worldRadius = be.getTopoWorldRadius();
        BlockPos origin = be.getBlockPos();
        double[] rawHeights = new double[TOPO_GRID_N * TOPO_GRID_N];
        for (int gz = 0; gz < TOPO_GRID_N; gz++) {
            double fz = (gz / (double) (TOPO_GRID_N - 1)) * 2.0 - 1.0;
            int wz = origin.getZ() + (int) Math.round(fz * worldRadius);
            for (int gx = 0; gx < TOPO_GRID_N; gx++) {
                double fx = (gx / (double) (TOPO_GRID_N - 1)) * 2.0 - 1.0;
                int wx = origin.getX() + (int) Math.round(fx * worldRadius);
                int h = level.hasChunkAt(new BlockPos(wx, origin.getY(), wz))
                        ? level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz)
                        : origin.getY();
                rawHeights[gz * TOPO_GRID_N + gx] = h;
            }
        }
        TopoGrid grid = HoloProjectorLogic.buildTopoGrid(rawHeights, TOPO_GRID_N, TOPO_RELIEF_H);

        ps.pushPose();
        float s = (float) be.getScale();
        ps.scale(s, s, s);
        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = ps.last();

        // Draw amber wireframe terrain relief grid
        for (int gz = 0; gz < TOPO_GRID_N; gz++) {
            float z0 = (float) (((gz / (double) (TOPO_GRID_N - 1)) * 2.0 - 1.0) * TOPO_HALF_W);
            for (int gx = 0; gx < TOPO_GRID_N; gx++) {
                float x0 = (float) (((gx / (double) (TOPO_GRID_N - 1)) * 2.0 - 1.0) * TOPO_HALF_W);
                float y0 = (float) grid.normalizedY()[gz * TOPO_GRID_N + gx];
                if (gx + 1 < TOPO_GRID_N) {
                    float x1 = (float) ((((gx + 1) / (double) (TOPO_GRID_N - 1)) * 2.0 - 1.0) * TOPO_HALF_W);
                    float y1 = (float) grid.normalizedY()[gz * TOPO_GRID_N + (gx + 1)];
                    line(vc, pose, x0, y0, z0, x1, y1, z0, r, g, b, 0.85f);
                }
                if (gz + 1 < TOPO_GRID_N) {
                    float z1 = (float) ((((gz + 1) / (double) (TOPO_GRID_N - 1)) * 2.0 - 1.0) * TOPO_HALF_W);
                    float y2 = (float) grid.normalizedY()[(gz + 1) * TOPO_GRID_N + gx];
                    line(vc, pose, x0, y0, z0, x0, y2, z1, r, g, b, 0.85f);
                }
            }
        }

        // Draw live Vec3 waypoint pins
        Vec3d originVec = new Vec3d(origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5);
        for (Vec3d pin : be.getPins()) {
            Vec3d local = HoloProjectorLogic.projectWorldPinToTable(
                    originVec, pin, worldRadius, TOPO_HALF_W, grid.minHeight(), grid.maxHeight(), TOPO_RELIEF_H);
            float px = (float) local.x();
            float py = (float) local.y();
            float pz = (float) local.z();
            line(vc, pose, px, 0f, pz, px, py + 0.25f, pz, 0.35f, 0.95f, 0.85f, 1.0f);
        }

        // Draw 60s Black-Box Flight-Recorder polyline & scrub cursor
        if (drawFlightTrack) {
            List<Vec3d> track = be.getFlightTrackSnapshot();
            for (int i = 0; i + 1 < track.size(); i++) {
                Vec3d a = HoloProjectorLogic.projectWorldPinToTable(
                        originVec, track.get(i), worldRadius, TOPO_HALF_W, grid.minHeight(), grid.maxHeight(), TOPO_RELIEF_H);
                Vec3d c = HoloProjectorLogic.projectWorldPinToTable(
                        originVec, track.get(i + 1), worldRadius, TOPO_HALF_W, grid.minHeight(), grid.maxHeight(), TOPO_RELIEF_H);
                line(vc, pose, (float) a.x(), (float) a.y(), (float) a.z(),
                        (float) c.x(), (float) c.y(), (float) c.z(), 0.45f, 1.0f, 0.65f, 1.0f);
            }
            if (!track.isEmpty()) {
                Vec3d cur = HoloProjectorLogic.projectWorldPinToTable(
                        originVec, be.getScrubMarkerPos(), worldRadius, TOPO_HALF_W, grid.minHeight(), grid.maxHeight(), TOPO_RELIEF_H);
                float mx = (float) cur.x(), my = (float) cur.y(), mz = (float) cur.z();
                line(vc, pose, mx - 0.08f, my, mz, mx + 0.08f, my, mz, 1f, 0.35f, 0.35f, 1f);
                line(vc, pose, mx, my - 0.08f, mz, mx, my + 0.08f, mz, 1f, 0.35f, 0.35f, 1f);
                line(vc, pose, mx, my, mz - 0.08f, mx, my, mz + 0.08f, 1f, 0.35f, 0.35f, 1f);
            }
        }
        ps.popPose();
    }

    private static void drawCube(VertexConsumer vc, PoseStack.Pose pose, float r, float g, float b) {
        float h = 0.5f;
        float[][] c = {
                {-h, -h, -h}, {h, -h, -h}, {h, -h, h}, {-h, -h, h},
                {-h, h, -h}, {h, h, -h}, {h, h, h}, {-h, h, h}
        };
        int[][] e = {{0,1},{1,2},{2,3},{3,0},{4,5},{5,6},{6,7},{7,4},{0,4},{1,5},{2,6},{3,7}};
        for (int[] edge : e) {
            float[] a = c[edge[0]], d = c[edge[1]];
            line(vc, pose, a[0], a[1], a[2], d[0], d[1], d[2], r, g, b, 0.95f);
        }
    }

    private static void drawOctahedron(VertexConsumer vc, PoseStack.Pose pose, float r, float g, float b) {
        float[][] v = {{0, 0.65f, 0}, {0, -0.65f, 0}, {0.5f, 0, 0}, {-0.5f, 0, 0}, {0, 0, 0.5f}, {0, 0, -0.5f}};
        int[][] e = {{0,2},{0,3},{0,4},{0,5},{1,2},{1,3},{1,4},{1,5},{2,4},{4,3},{3,5},{5,2}};
        for (int[] edge : e) {
            float[] a = v[edge[0]], d = v[edge[1]];
            line(vc, pose, a[0], a[1], a[2], d[0], d[1], d[2], r, g, b, 0.95f);
        }
    }

    private static void drawPyramid(VertexConsumer vc, PoseStack.Pose pose, float r, float g, float b) {
        float[][] v = {{0, 0.6f, 0}, {-0.5f, -0.4f, -0.5f}, {0.5f, -0.4f, -0.5f}, {0.5f, -0.4f, 0.5f}, {-0.5f, -0.4f, 0.5f}};
        int[][] e = {{0,1},{0,2},{0,3},{0,4},{1,2},{2,3},{3,4},{4,1}};
        for (int[] edge : e) {
            float[] a = v[edge[0]], d = v[edge[1]];
            line(vc, pose, a[0], a[1], a[2], d[0], d[1], d[2], r, g, b, 0.95f);
        }
    }

    private static void drawRing(VertexConsumer vc, PoseStack.Pose pose, float r, float g, float b, int segs) {
        for (int i = 0; i < segs; i++) {
            double a0 = (2.0 * Math.PI * i) / segs;
            double a1 = (2.0 * Math.PI * (i + 1)) / segs;
            line(vc, pose,
                    (float) (Math.cos(a0) * 0.55), 0f, (float) (Math.sin(a0) * 0.55),
                    (float) (Math.cos(a1) * 0.55), 0f, (float) (Math.sin(a1) * 0.55),
                    r, g, b, 0.95f);
        }
    }

    private static void line(
            VertexConsumer vc, PoseStack.Pose pose,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float r, float g, float b, float a
    ) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-5f ? dx / len : 0f;
        float ny = len > 1e-5f ? dy / len : 1f;
        float nz = len > 1e-5f ? dz / len : 0f;
        vc.addVertex(pose.pose(), x0, y0, z0).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose.pose(), x1, y1, z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
    }
}
