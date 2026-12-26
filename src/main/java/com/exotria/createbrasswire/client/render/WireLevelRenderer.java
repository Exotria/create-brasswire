package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.world.PosUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Level-pass catenary wire renderer with per-slot 3D chip anchors, same-block jumper arcs,
 * smooth distance fade, invisibility past {@code wireVisualCutoff}, and Sable sublevel projection.
 */
public final class WireLevelRenderer {

    private record RenderEdge(
            Vec3 globalStart,
            Vec3 globalEnd,
            double camDistSqr,
            double spanLength,
            int colorRgb,
            boolean stubOnly,
            boolean sameBlockJumper
    ) {}

    private WireLevelRenderer() {}

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Player player = mc.player;
        if (level == null || player == null) {
            return;
        }

        BrasswireConfig.WireVisibilityMode mode = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.wireVisibilityMode.get()
                : BrasswireConfig.WireVisibilityMode.NORMAL;
        if (mode == BrasswireConfig.WireVisibilityMode.HIDDEN) {
            return;
        }

        boolean holdingTool = player.getMainHandItem().getItem() instanceof WiringToolItem
                || player.getOffhandItem().getItem() instanceof WiringToolItem;
        if (mode == BrasswireConfig.WireVisibilityMode.TOOL_ONLY && !holdingTool) {
            return;
        }

        double fadeStart = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.wireFadeStart.get() : 24.0;
        double cutoff = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.wireVisualCutoff.get() : 32.0;
        int frameCap = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.maxRenderedWiresPerFrame.get() : 512;

        Set<BlockPos> nodes = ClientWireRegistry.getNodes(level);
        if (nodes.isEmpty()) {
            return;
        }

        Vec3 camPos = event.getCamera().getPosition();
        List<RenderEdge> edges = new ArrayList<>();

        for (BlockPos receiverPos : nodes) {
            if (!level.isLoaded(receiverPos)) {
                continue;
            }
            if (!(level.getBlockEntity(receiverPos) instanceof AbstractWireBlockEntity be)) {
                continue;
            }
            GridPos recvGrid = PosUtil.toGrid(receiverPos);
            int slotCount = be.getSlotCount();

            for (int recvSlot = 0; recvSlot < slotCount; recvSlot++) {
                if (!be.isSlotOccupied(recvSlot)) {
                    continue;
                }
                WireNode recvNode = be.getNodeForSlot(recvSlot);
                if (recvNode == null || recvNode.getInputConnections().isEmpty()) {
                    continue;
                }
                Vec3 endGlobal = SableHelper.projectToGlobal(level, be.getWireAnchorWorld(recvSlot));

                for (WireConnection conn : recvNode.getInputConnections().values()) {
                    BlockPos srcPos = PosUtil.toBlock(conn.resolveSourcePos(recvGrid));
                    if (!level.isLoaded(srcPos)) {
                        continue;
                    }
                    Vec3 srcLocalWorld;
                    if (level.getBlockEntity(srcPos) instanceof AbstractWireBlockEntity srcBe) {
                        srcLocalWorld = srcBe.getWireAnchorWorld(conn.sourceSlot());
                    } else {
                        srcLocalWorld = Vec3.atCenterOf(srcPos);
                    }
                    Vec3 startGlobal = SableHelper.projectToGlobal(level, srcLocalWorld);
                    double span = startGlobal.distanceTo(endGlobal);
                    Vec3 mid = startGlobal.add(endGlobal).scale(0.5);
                    double camDistSqr = camPos.distanceToSqr(mid);

                    boolean pastCutoff = span > cutoff || camDistSqr > cutoff * cutoff;
                    if (pastCutoff) {
                        if (holdingTool && camPos.distanceToSqr(endGlobal) <= cutoff * cutoff) {
                            edges.add(new RenderEdge(startGlobal, endGlobal, camPos.distanceToSqr(endGlobal), span, conn.colorRgb(), true, false));
                        }
                        continue;
                    }

                    boolean stubOnly = (mode == BrasswireConfig.WireVisibilityMode.STUBS_ONLY);
                    boolean sameBlock = srcPos.equals(receiverPos);
                    edges.add(new RenderEdge(startGlobal, endGlobal, camDistSqr, span, conn.colorRgb(), stubOnly, sameBlock));
                }
            }
        }

        if (edges.isEmpty()) {
            return;
        }
        if (edges.size() > frameCap) {
            edges.sort(Comparator.comparingDouble(RenderEdge::camDistSqr));
            edges = edges.subList(0, frameCap);
        }

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();

        for (RenderEdge edge : edges) {
            float alpha = computeAlpha(Math.max(Math.sqrt(edge.camDistSqr), edge.spanLength), fadeStart, cutoff);
            if (edge.stubOnly) {
                alpha = 0.85f;
                drawStub(consumer, pose, edge.globalEnd, edge.globalStart, edge.colorRgb, alpha);
            } else if (alpha > 0.02f) {
                int segments = edge.sameBlockJumper ? 6 : chooseLodSegments(edge.camDistSqr);
                drawWireCurve(consumer, pose, edge.globalStart, edge.globalEnd, edge.colorRgb, alpha, segments, edge.sameBlockJumper);
            }
        }

        buffers.endBatch(RenderType.lines());
        poseStack.popPose();
    }

    private static float computeAlpha(double distance, double fadeStart, double cutoff) {
        if (distance <= fadeStart) {
            return 1.0f;
        }
        if (distance >= cutoff || cutoff <= fadeStart) {
            return 0.0f;
        }
        return (float) (1.0 - (distance - fadeStart) / (cutoff - fadeStart));
    }

    private static int chooseLodSegments(double camDistSqr) {
        if (camDistSqr < 16.0 * 16.0) {
            return 12;
        }
        if (camDistSqr < 24.0 * 24.0) {
            return 6;
        }
        return 3;
    }

    private static void drawStub(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 anchor,
            Vec3 toward,
            int rgb,
            float alpha
    ) {
        Vec3 dir = toward.subtract(anchor);
        double len = dir.length();
        Vec3 tip = len > 1e-6 ? anchor.add(dir.scale(0.35 / len)) : anchor.add(0, 0.35, 0);
        emitLine(consumer, pose, anchor, tip, rgb, alpha);
    }

    private static void drawWireCurve(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 start,
            Vec3 end,
            int rgb,
            float alpha,
            int segments,
            boolean sameBlockJumper
    ) {
        double dist = start.distanceTo(end);
        // Same-block chip-to-chip jumper wires arch gently upward so they don't clip into the block surface
        double verticalBend = sameBlockJumper ? -0.10 : Math.min(1.5, dist * 0.08);
        Vec3 prev = start;
        for (int i = 1; i <= segments; i++) {
            double t = (double) i / segments;
            double x = start.x + (end.x - start.x) * t;
            double y = start.y + (end.y - start.y) * t - verticalBend * 4.0 * t * (1.0 - t);
            double z = start.z + (end.z - start.z) * t;
            Vec3 next = new Vec3(x, y, z);
            emitLine(consumer, pose, prev, next, rgb, alpha);
            prev = next;
        }
    }

    private static void emitLine(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 a,
            Vec3 b,
            int rgb,
            float alpha
    ) {
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float bl = (rgb & 0xFF) / 255.0f;
        float dx = (float) (b.x - a.x);
        float dy = (float) (b.y - a.y);
        float dz = (float) (b.z - a.z);
        float invLen = (float) (1.0 / Math.max(1e-5, Math.sqrt(dx * dx + dy * dy + dz * dz)));
        float nx = dx * invLen;
        float ny = dy * invLen;
        float nz = dz * invLen;

        consumer.addVertex(pose, (float) a.x, (float) a.y, (float) a.z)
                .setColor(r, g, bl, alpha)
                .setNormal(pose, nx, ny, nz);
        consumer.addVertex(pose, (float) b.x, (float) b.y, (float) b.z)
                .setColor(r, g, bl, alpha)
                .setNormal(pose, nx, ny, nz);
    }
}
