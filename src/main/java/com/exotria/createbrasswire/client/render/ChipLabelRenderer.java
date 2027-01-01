package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.core.port.ChipLabelLayout;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * High-FPS batched in-world renderer for 1-line readable 3x3 chip labels.
 *
 * <p>Performance guardrails:
 * <ul>
 *     <li>Iterates only {@link ClientWireRegistry} nodes; skips unlabeled boards in nanoseconds.</li>
 *     <li>Tight distance cull ({@code chipLabelRenderDistance}, default 14 blocks) + back-face plane cull.</li>
 *     <li>Hard per-frame label cap ({@code maxRenderedChipLabelsPerFrame}, default 128).</li>
 *     <li>Flush-mounted in the 1px chip-grid gaps beneath raised wire arcs (with automatic opposite-edge
 *         flipping when wires crowd a chip's preferred edge) so labels never overlap chips or clash with wires.</li>
 * </ul>
 */
public final class ChipLabelRenderer {

    private ChipLabelRenderer() {}

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Font font = mc.font;
        if (level == null || font == null) {
            return;
        }

        double maxDist = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.chipLabelRenderDistance.get()
                : 14.0;
        double maxDistSqr = maxDist * maxDist;
        int labelBudget = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.maxRenderedChipLabelsPerFrame.get()
                : 128;

        Vec3 camPos = event.getCamera().getPosition();
        java.util.List<BlockPos> nodes = ClientWireRegistry.getNodesNearGlobal(level, camPos, maxDist + 2.0);
        if (nodes.isEmpty()) {
            return;
        }
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        int renderedLabels = 0;
        boolean pushedWorld = false;

        for (BlockPos pos : nodes) {
            if (renderedLabels >= labelBudget) {
                break;
            }
            if (!level.isLoaded(pos)) {
                continue;
            }
            if (!(level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) || be.getSlotCount() <= 1) {
                continue;
            }

            // Fast zero-allocation label bitmask check
            int labeledMask = 0;
            int labelPlateMask = 0;
            int slotCount = Math.min(ChipGridGeometry.MAX_SLOTS, be.getSlotCount());
            WireGateBlockEntity gateBe = (be instanceof WireGateBlockEntity g) ? g : null;
            for (int s = 0; s < slotCount; s++) {
                if (!be.isSlotOccupied(s)) {
                    continue;
                }
                String raw = be.getSlotCustomLabel(s);
                if (raw != null && !raw.isBlank()) {
                    labeledMask |= (1 << s);
                    if (gateBe != null && gateBe.getSlot(s).getKind() == ChipSlotKind.LABEL_PLATE) {
                        labelPlateMask |= (1 << s);
                    }
                }
            }
            if (labeledMask == 0) {
                continue;
            }

            // Distance & back-face camera culling (Sable-sublevel safe)
            Vec3 blockCenterGlobal = SableHelper.projectToGlobal(level, Vec3.atCenterOf(pos));
            if (camPos.distanceToSqr(blockCenterGlobal) > maxDistSqr) {
                continue;
            }
            BlockState state = be.getBlockState();
            if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
                continue;
            }
            AttachFace face = state.getValue(AbstractWireBlock.FACE);
            Direction facing = state.getValue(AbstractWireBlock.FACING);

            if (!SableHelper.isInSubLevel(level, pos)) {
                Vec3 normal = surfaceNormal(face, facing);
                Vec3 toCam = camPos.subtract(blockCenterGlobal);
                if (toCam.x * normal.x + toCam.y * normal.y + toCam.z * normal.z < -0.15) {
                    continue;
                }
            }

            if (!pushedWorld) {
                poseStack.pushPose();
                poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
                pushedWorld = true;
            }

            int packedLight = sampleSoftLight(level, pos);
            for (int s = 0; s < slotCount && renderedLabels < labelBudget; s++) {
                if ((labeledMask & (1 << s)) == 0) {
                    continue;
                }
                String text = ChipLabelLayout.formatOneLine(be.getSlotCustomLabel(s));
                if (text.isEmpty()) {
                    continue;
                }

                boolean isPlaque = (labelPlateMask & (1 << s)) != 0;
                int bottomWires = 0;
                int topWires = 0;
                if (!isPlaque) {
                    int[] edgeWires = countEdgeWireAnchors(be, s, face, facing);
                    bottomWires = edgeWires[0];
                    topWires = edgeWires[1];
                }
                boolean oppFree = ChipLabelLayout.isOppositeGapFree(s, labeledMask, labelPlateMask);
                ChipLabelLayout.Placement placement = ChipLabelLayout.choosePlacement(
                        s, isPlaque, bottomWires, topWires, oppFree);
                ChipLabelLayout.LabelStrip strip = ChipLabelLayout.computeStrip(s, placement);

                drawLabelStrip(poseStack, buffers, font, pos, face, facing, strip, text, isPlaque, packedLight);
                renderedLabels++;
            }
        }

        if (pushedWorld) {
            buffers.endBatch();
            poseStack.popPose();
        }
    }

    private static void drawLabelStrip(
            PoseStack poseStack,
            MultiBufferSource buffers,
            Font font,
            BlockPos pos,
            AttachFace face,
            Direction facing,
            ChipLabelLayout.LabelStrip strip,
            String text,
            boolean isPlaque,
            int packedLight
    ) {
        float u = strip.uCenterPx() / 16.0f;
        float v = strip.vCenterPx() / 16.0f;
        float zOut = strip.heightOffSurfaceBlocks();

        poseStack.pushPose();
        poseStack.translate(pos.getX(), pos.getY(), pos.getZ());

        switch (face) {
            case FLOOR -> {
                poseStack.translate(u, zOut, v);
                poseStack.mulPose(Axis.XP.rotationDegrees(-90.0f));
            }
            case CEILING -> {
                poseStack.translate(u, 1.0f - zOut, v);
                poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
            }
            case WALL -> {
                switch (facing) {
                    case SOUTH -> poseStack.translate(u, v, zOut);
                    case NORTH -> {
                        poseStack.translate(u, v, 1.0f - zOut);
                        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f));
                    }
                    case EAST -> {
                        poseStack.translate(zOut, v, u);
                        poseStack.mulPose(Axis.YP.rotationDegrees(90.0f));
                    }
                    case WEST -> {
                        poseStack.translate(1.0f - zOut, v, u);
                        poseStack.mulPose(Axis.YP.rotationDegrees(-90.0f));
                    }
                    default -> poseStack.translate(u, v, zOut);
                }
            }
        }

        // Virtual coordinates centered at (0,0) across the strip width/height (84x17 virtual px)
        float worldW = strip.widthPx() / 16.0f;
        float worldH = strip.heightPx() / 16.0f;
        float virtW = 84.0f;
        float virtH = Math.max(14.0f, virtW * (worldH / worldW));
        float sx = worldW / virtW;
        float sy = worldH / virtH;
        poseStack.scale(sx, -sy, sx);

        Matrix4f mat = poseStack.last().pose();
        float halfW = virtW * 0.5f;
        float halfH = virtH * 0.5f;

        // Engraved brass nameplate strip (opaque dark slate with crisp warm brass border)
        int bgArgb = isPlaque ? 0xFF141B26 : 0xFF0E141D;
        int rimArgb = isPlaque ? 0xFFE0B152 : 0xFFC69238;
        drawQuad(buffers, mat, -halfW, -halfH, halfW, halfH, 0.0f, bgArgb, packedLight);
        drawQuad(buffers, mat, -halfW, -halfH, halfW, -halfH + 1.1f, 0.35f, rimArgb, packedLight);
        drawQuad(buffers, mat, -halfW, halfH - 1.1f, halfW, halfH, 0.35f, rimArgb, packedLight);

        // Fit 1-line label cleanly inside strip with padding
        int rawW = Math.max(1, font.width(text));
        float maxTextW = virtW - 6.0f;
        float maxTextScale = Math.min(1.15f, (virtH - 3.5f) / 8.0f);
        float textScale = Math.min(maxTextScale, maxTextW / rawW);

        poseStack.pushPose();
        poseStack.translate(0.0f, -4.0f * textScale, 0.65f);
        poseStack.scale(textScale, textScale, 1.0f);
        float textHalfW = rawW * 0.5f;
        int textColor = isPlaque ? 0xFFFEF3C7 : 0xFFFDE68A;
        font.drawInBatch(
                text,
                -textHalfW,
                0,
                textColor,
                false,
                poseStack.last().pose(),
                buffers,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
        );
        poseStack.popPose();

        poseStack.popPose();
    }

    private static int[] countEdgeWireAnchors(
            AbstractWireBlockEntity be,
            int slot,
            AttachFace face,
            Direction facing
    ) {
        int bottom = 0;
        int top = 0;
        WireNode node = be.getNodeForSlot(slot);
        if (node == null || node.getInputConnections().isEmpty()) {
            return new int[]{0, 0};
        }
        int row = Math.max(0, Math.min(2, slot / 3));
        double centerV = (row == 0 ? 3.0 : (row == 1 ? 8.0 : 13.0)) / 16.0;
        for (WireConnection conn : node.getInputConnections().values()) {
            Vec3d anchor = conn.receiverAnchor();
            if (anchor == null) {
                continue;
            }
            double anchorV = (face == AttachFace.WALL) ? anchor.y() : anchor.z();
            if (anchorV < centerV - 0.04) {
                bottom++;
            } else if (anchorV > centerV + 0.04) {
                top++;
            }
        }
        return new int[]{bottom, top};
    }

    private static Vec3 surfaceNormal(AttachFace face, Direction facing) {
        if (face == AttachFace.FLOOR) {
            return new Vec3(0, 1, 0);
        }
        if (face == AttachFace.CEILING) {
            return new Vec3(0, -1, 0);
        }
        return new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
    }

    private static int sampleSoftLight(ClientLevel level, BlockPos pos) {
        int raw = LevelRenderer.getLightColor(level, pos);
        int block = Math.max(6, LightTexture.block(raw));
        int sky = Math.max(6, LightTexture.sky(raw));
        return LightTexture.pack(block, sky);
    }

    private static void drawQuad(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x0,
            float y0,
            float x1,
            float y1,
            float z,
            int argb,
            int light
    ) {
        VertexConsumer vc = buffers.getBuffer(RenderType.textBackground());
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        vc.addVertex(mat, x0, y1, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1, y1, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1, y0, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x0, y0, z).setColor(r, g, b, a).setLight(light);
    }
}
