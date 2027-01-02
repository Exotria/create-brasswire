package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.ChipSlotModule;
import com.exotria.createbrasswire.content.gate.module.MicroBargraphSlotModule;
import com.exotria.createbrasswire.content.gate.module.MicroDialSlotModule;
import com.exotria.createbrasswire.content.gate.module.MicroScopeSlotModule;
import com.exotria.createbrasswire.content.gate.module.MiniDigitsSlotModule;
import com.exotria.createbrasswire.core.readout.MiniReadoutMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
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

import java.util.List;

/**
 * Lightweight batched in-world overlay renderer for 3x3 live mini-readouts (Mini 3-Digit Indicator,
 * Micro-Dial needle, Micro-Bargraph segments, and Micro-Scope sparkline).
 *
 * <p>Drawing dynamic faces here keeps chunk meshes static so live telemetry never triggers
 * chunk rebuilds. Uses generous virtual Z spacing and distance/back-face culling matching
 * {@link ChipLabelRenderer}.
 */
public final class MiniReadoutRenderer {

    private static final float FACE_Z_OFFSET = 2.04f / 16.0f;
    private static final float INNER_SIZE_BLOCKS = 3.2f / 16.0f;
    private static final float VIRT_SIZE = 32.0f;
    private static final float[] CELL_CENTER_PX = {3.0f, 8.0f, 13.0f};
    private static final int MAX_READOUTS_PER_FRAME = 128;

    private MiniReadoutRenderer() {}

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

        Vec3 camPos = event.getCamera().getPosition();
        List<BlockPos> nodes = ClientWireRegistry.getNodesNearGlobal(level, camPos, maxDist + 2.0);
        if (nodes.isEmpty()) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        int rendered = 0;
        boolean pushedWorld = false;

        for (BlockPos pos : nodes) {
            if (rendered >= MAX_READOUTS_PER_FRAME) {
                break;
            }
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof WireGateBlockEntity gateBe)) {
                continue;
            }

            // Zero-allocation check for any dynamic readout slot on this 3x3 board
            int mask = 0;
            for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
                if (!gateBe.isSlotOccupied(s)) {
                    continue;
                }
                ChipSlotModule mod = gateBe.getSlot(s).getModule();
                if (mod instanceof MiniDigitsSlotModule
                        || mod instanceof MicroDialSlotModule
                        || mod instanceof MicroBargraphSlotModule
                        || mod instanceof MicroScopeSlotModule
                        || mod instanceof com.exotria.createbrasswire.content.gate.module.CamSequencerSlotModule
                        || mod instanceof com.exotria.createbrasswire.content.gate.module.CurveLutSlotModule
                        || mod instanceof com.exotria.createbrasswire.content.gate.module.ChronometerSlotModule) {
                    mask |= (1 << s);
                }
            }
            if (mask == 0) {
                continue;
            }

            Vec3 centerGlobal = SableHelper.projectToGlobal(level, Vec3.atCenterOf(pos));
            if (camPos.distanceToSqr(centerGlobal) > maxDistSqr) {
                continue;
            }
            BlockState state = gateBe.getBlockState();
            if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
                continue;
            }
            AttachFace face = state.getValue(AbstractWireBlock.FACE);
            Direction facing = state.getValue(AbstractWireBlock.FACING);

            if (!SableHelper.isInSubLevel(level, pos)) {
                Vec3 normal = surfaceNormal(face, facing);
                Vec3 toCam = camPos.subtract(centerGlobal);
                if (toCam.x * normal.x + toCam.y * normal.y + toCam.z * normal.z < -0.15) {
                    continue;
                }
            }

            if (!pushedWorld) {
                poseStack.pushPose();
                poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
                pushedWorld = true;
            }

            for (int s = 0; s < ChipGridGeometry.MAX_SLOTS && rendered < MAX_READOUTS_PER_FRAME; s++) {
                if ((mask & (1 << s)) == 0) {
                    continue;
                }
                ChipSlotModule mod = gateBe.getSlot(s).getModule();
                pushSlotTransform(poseStack, pos, face, facing, s);
                if (mod instanceof MiniDigitsSlotModule digits) {
                    drawMiniDigits(poseStack, buffers, font, digits);
                } else if (mod instanceof MicroDialSlotModule dial) {
                    drawMicroDial(poseStack, buffers, dial);
                } else if (mod instanceof MicroBargraphSlotModule bar) {
                    drawMicroBargraph(poseStack, buffers, bar);
                } else if (mod instanceof MicroScopeSlotModule scope) {
                    drawMicroScope(poseStack, buffers, scope);
                } else if (mod instanceof com.exotria.createbrasswire.content.gate.module.CamSequencerSlotModule cam) {
                    drawCamSequencer(poseStack, buffers, cam);
                } else if (mod instanceof com.exotria.createbrasswire.content.gate.module.CurveLutSlotModule lut) {
                    drawCurveLut(poseStack, buffers, lut);
                } else if (mod instanceof com.exotria.createbrasswire.content.gate.module.ChronometerSlotModule clk) {
                    drawChronometer(poseStack, buffers, clk);
                }
                poseStack.popPose();
                rendered++;
            }
        }

        if (pushedWorld) {
            buffers.endBatch();
            poseStack.popPose();
        }
    }

    private static void pushSlotTransform(
            PoseStack poseStack,
            BlockPos pos,
            AttachFace face,
            Direction facing,
            int slot
    ) {
        int col = slot % 3;
        int row = slot / 3;
        float u = CELL_CENTER_PX[col] / 16.0f;
        float v = CELL_CENTER_PX[row] / 16.0f;

        poseStack.pushPose();
        poseStack.translate(pos.getX(), pos.getY(), pos.getZ());

        switch (face) {
            case FLOOR -> {
                poseStack.translate(u, FACE_Z_OFFSET, v);
                poseStack.mulPose(Axis.XP.rotationDegrees(-90.0f));
                poseStack.mulPose(Axis.ZP.rotationDegrees(-topUvRotationDegrees(facing)));
            }
            case CEILING -> {
                poseStack.translate(u, 1.0f - FACE_Z_OFFSET, v);
                poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
                poseStack.mulPose(Axis.ZP.rotationDegrees(topUvRotationDegrees(facing)));
            }
            case WALL -> {
                switch (facing) {
                    case SOUTH -> poseStack.translate(u, v, FACE_Z_OFFSET);
                    case NORTH -> {
                        poseStack.translate(u, v, 1.0f - FACE_Z_OFFSET);
                        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f));
                    }
                    case EAST -> {
                        poseStack.translate(FACE_Z_OFFSET, v, u);
                        poseStack.mulPose(Axis.YP.rotationDegrees(90.0f));
                    }
                    case WEST -> {
                        poseStack.translate(1.0f - FACE_Z_OFFSET, v, u);
                        poseStack.mulPose(Axis.YP.rotationDegrees(-90.0f));
                    }
                    default -> poseStack.translate(u, v, FACE_Z_OFFSET);
                }
            }
        }

        float scale = INNER_SIZE_BLOCKS / VIRT_SIZE;
        poseStack.scale(scale, -scale, scale);
    }

    private static float topUvRotationDegrees(Direction facing) {
        return switch (facing) {
            case EAST -> 90.0f;
            case SOUTH -> 180.0f;
            case WEST -> 270.0f;
            default -> 0.0f;
        };
    }

    private static void drawMiniDigits(
            PoseStack poseStack,
            MultiBufferSource buffers,
            Font font,
            MiniDigitsSlotModule digits
    ) {
        String text = digits.getFormattedText();
        if (text == null || text.isEmpty()) {
            text = "0";
        }
        int rawW = Math.max(1, font.width(text));
        float maxW = 28.0f;
        float textScale = Math.min(1.55f, maxW / rawW);
        int argb = 0xFF000000 | (digits.getTintRgb() & 0xFFFFFF);

        poseStack.pushPose();
        poseStack.translate(0.0f, -4.0f * textScale, 0.75f);
        poseStack.scale(textScale, textScale, 1.0f);
        font.drawInBatch(
                text,
                -rawW * 0.5f,
                0,
                argb,
                false,
                poseStack.last().pose(),
                buffers,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
        );
        poseStack.popPose();
    }

    private static void drawMicroDial(
            PoseStack poseStack,
            MultiBufferSource buffers,
            MicroDialSlotModule dial
    ) {
        Matrix4f baseMat = poseStack.last().pose();
        int accentArgb = 0xFF000000 | (dial.getTintRgb() & 0xFFFFFF);

        // Subtle outer dial ticks (-135, -67.5, 0, +67.5, +135 deg)
        for (int i = 0; i <= 4; i++) {
            float deg = -135.0f + i * 67.5f;
            float rad = (float) Math.toRadians(deg - 90.0f);
            float cx = (float) Math.cos(rad) * 11.5f;
            float cy = (float) Math.sin(rad) * 11.5f;
            int tickColor = (i == 4) ? 0xFFEF4444 : 0xFFCBD5E1;
            drawQuad(buffers, baseMat, cx - 1.1f, cy - 1.1f, cx + 1.1f, cy + 1.1f, 0.1f, tickColor);
        }

        // Rotated analog needle
        float angleDeg = MiniReadoutMath.dialAngleDeg(dial.getNormalizedValue());
        poseStack.pushPose();
        poseStack.translate(0.0f, 1.5f, 0.55f);
        poseStack.mulPose(Axis.ZP.rotationDegrees(angleDeg));
        Matrix4f nMat = poseStack.last().pose();
        drawQuad(buffers, nMat, -1.0f, -12.0f, 1.0f, 2.0f, 0.0f, accentArgb);
        poseStack.popPose();

        // Brass center hub cap
        drawQuad(buffers, baseMat, -2.2f, -0.7f, 2.2f, 3.7f, 1.0f, 0xFFE5B84B);
    }

    private static void drawMicroBargraph(
            PoseStack poseStack,
            MultiBufferSource buffers,
            MicroBargraphSlotModule bar
    ) {
        Matrix4f mat = poseStack.last().pose();
        int lit = bar.getLitSegments();
        boolean custom = bar.hasCustomColor();
        int customArgb = 0xFF000000 | (bar.getTintRgb() & 0xFFFFFF);

        float barBottom = 13.0f;
        float pitch = 3.25f;
        float height = 2.2f;
        for (int i = 0; i < MiniReadoutMath.BARGRAPH_SEGMENTS; i++) {
            float y1 = barBottom - i * pitch;
            float y0 = y1 - height;
            boolean isOn = i < lit;
            int argb;
            float z;
            if (isOn) {
                argb = custom ? customArgb : (0xFF000000 | MiniReadoutMath.bargraphSegmentColor(i, MiniReadoutMath.BARGRAPH_SEGMENTS));
                z = 0.55f;
            } else {
                argb = 0xFF1F2937;
                z = 0.1f;
            }
            drawQuad(buffers, mat, -9.0f, y0, 9.0f, y1, z, argb);
        }
    }

    private static void drawMicroScope(
            PoseStack poseStack,
            MultiBufferSource buffers,
            MicroScopeSlotModule scope
    ) {
        Matrix4f mat = poseStack.last().pose();
        byte[] samples = scope.getSamplesCopy();
        int lineArgb = 0xFF000000 | (scope.getTintRgb() & 0xFFFFFF);

        // Subtle CRT reticle crosshairs
        drawQuad(buffers, mat, -13.0f, -0.4f, 13.0f, 0.4f, 0.1f, 0xFF1E3A34);
        drawQuad(buffers, mat, -0.4f, -11.0f, 0.4f, 11.0f, 0.1f, 0xFF1E3A34);

        if (samples.length == 0) {
            return;
        }
        if (samples.length == 1) {
            float y = 10.5f - MiniReadoutMath.decodeScopeSample(samples[0]) * 21.0f;
            drawQuad(buffers, mat, -1.6f, y - 1.6f, 1.6f, y + 1.6f, 0.6f, lineArgb);
            return;
        }

        float stepX = 24.0f / (MiniReadoutMath.SCOPE_SAMPLES - 1);
        float startX = 12.0f - (samples.length - 1) * stepX;
        for (int i = 0; i < samples.length - 1; i++) {
            float x0 = startX + i * stepX;
            float x1 = x0 + stepX;
            float y0 = 10.5f - MiniReadoutMath.decodeScopeSample(samples[i]) * 21.0f;
            float y1 = 10.5f - MiniReadoutMath.decodeScopeSample(samples[i + 1]) * 21.0f;
            drawThickSegment(buffers, mat, x0, y0, x1, y1, 0.9f, 0.6f, lineArgb);
        }
    }

    private static void drawCamSequencer(
            PoseStack poseStack,
            MultiBufferSource buffers,
            com.exotria.createbrasswire.content.gate.module.CamSequencerSlotModule cam
    ) {
        Matrix4f mat = poseStack.last().pose();
        var data = cam.getData();
        int trackCount = Math.max(1, Math.min(8, data.trackCount()));
        int stepCount = Math.max(2, data.stepCount());
        int activeStep = Math.max(0, Math.min(stepCount - 1, cam.getActiveStep()));

        float left = -12.5f;
        float right = 12.5f;
        float width = right - left;
        float top = -11.5f;
        float bottom = 11.5f;
        float totalH = bottom - top;
        float rowStep = totalH / trackCount;
        float barH = Math.max(1.2f, rowStep - 1.1f);

        int[] trackPalette = {
                0xFFE8B54A, 0xFF4BE0B8, 0xFFE88848, 0xFF66C8F2,
                0xFFD492E8, 0xFF9EE864, 0xFFF26D7D, 0xFFCED8E0
        };

        for (int t = 0; t < trackCount; t++) {
            var track = data.track(t);
            float y0 = top + t * rowStep + (rowStep - barH) * 0.5f;
            float y1 = y0 + barH;
            int color = trackPalette[t % trackPalette.length];
            for (var sp : track.spans()) {
                if (sp.startStep() >= stepCount) {
                    break;
                }
                int clippedEnd = Math.min(sp.endStep(), stepCount - 1);
                float x0 = left + (sp.startStep() / (float) stepCount) * width;
                float x1 = left + ((clippedEnd + 1) / (float) stepCount) * width;
                if (x1 - x0 < 0.8f) {
                    x1 = x0 + 0.8f;
                }
                boolean activeNow = sp.contains(activeStep);
                int spanArgb = activeNow ? 0xFFFFF4B8 : color;
                drawQuad(buffers, mat, x0, y0, x1, y1, 0.45f, spanArgb);
            }
        }

        // Crisp sweeping playhead cursor bar (amber-white when playing, dim gold when paused)
        float headX = left + ((activeStep + 0.5f) / (float) stepCount) * width;
        int headArgb = cam.isRunning() ? 0xFF7CF8A4 : 0xFFFFE082;
        drawQuad(buffers, mat, headX - 0.65f, top - 0.5f, headX + 0.65f, bottom + 0.5f, 0.90f, headArgb);
    }

    private static void drawCurveLut(
            PoseStack poseStack,
            MultiBufferSource buffers,
            com.exotria.createbrasswire.content.gate.module.CurveLutSlotModule lut
    ) {
        Matrix4f mat = poseStack.last().pose();
        var curve = lut.getCurve();

        float left = -11.5f;
        float right = 11.5f;
        float width = right - left;
        float top = -10.5f;
        float bottom = 10.5f;
        float height = bottom - top;

        // Subtle dark-teal center crosshair
        drawQuad(buffers, mat, left, -0.35f, right, 0.35f, 0.10f, 0xFF1E3A38);
        drawQuad(buffers, mat, -0.35f, top, 0.35f, bottom, 0.10f, 0xFF1E3A38);

        // Piecewise curve segments sampled across [0..1]
        final int steps = 16;
        float prevX = left;
        float prevY = bottom - (float) curve.evaluateNormalized(0.0) * height;
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            float nx = left + (float) t * width;
            float ny = bottom - (float) curve.evaluateNormalized(t) * height;
            drawThickSegment(buffers, mat, prevX, prevY, nx, ny, 0.85f, 0.45f, 0xFF4CE0D8);
            prevX = nx;
            prevY = ny;
        }

        // Control point pips in warm brass gold
        for (var pt : curve.points()) {
            float px = left + (float) pt.x() * width;
            float py = bottom - (float) pt.y() * height;
            drawQuad(buffers, mat, px - 1.15f, py - 1.15f, px + 1.15f, py + 1.15f, 0.65f, 0xFFF2C864);
        }

        // Live operating point dot (bright emerald with dark rim)
        float opX = left + (float) Math.max(0.0, Math.min(1.0, lut.getLastNormIn())) * width;
        float opY = bottom - (float) Math.max(0.0, Math.min(1.0, lut.getLastNormOut())) * height;
        drawQuad(buffers, mat, opX - 2.1f, opY - 2.1f, opX + 2.1f, opY + 2.1f, 0.80f, 0xFF0E241E);
        drawQuad(buffers, mat, opX - 1.5f, opY - 1.5f, opX + 1.5f, opY + 1.5f, 0.90f, 0xFF66FA9A);
    }

    private static void drawChronometer(
            PoseStack poseStack,
            MultiBufferSource buffers,
            com.exotria.createbrasswire.content.gate.module.ChronometerSlotModule clk
    ) {
        Matrix4f mat = poseStack.last().pose();
        double minAngle = (clk.getLastMinute() / 60.0) * Math.PI * 2.0;
        double hrAngle = (((clk.getLastHour() % 12) + clk.getLastMinute() / 60.0) / 12.0) * Math.PI * 2.0;

        // Hour hand (shorter, thicker warm gold)
        float hx = (float) (Math.sin(hrAngle) * 5.8);
        float hy = (float) (-Math.cos(hrAngle) * 5.8);
        drawThickSegment(buffers, mat, 0.0f, 0.0f, hx, hy, 1.05f, 0.50f, 0xFFF2C864);

        // Minute hand (longer, crisp ivory-cyan)
        float mx = (float) (Math.sin(minAngle) * 9.0);
        float my = (float) (-Math.cos(minAngle) * 9.0);
        drawThickSegment(buffers, mat, 0.0f, 0.0f, mx, my, 0.72f, 0.70f, 0xFFE6F4FA);

        // Center brass boss (flashes crimson when Alarm is active)
        int bossCol = clk.isLastAlarm() ? 0xFFF85454 : 0xFFFFE082;
        drawQuad(buffers, mat, -1.5f, -1.5f, 1.5f, 1.5f, 0.90f, bossCol);
    }

    private static void drawThickSegment(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x0,
            float y0,
            float x1,
            float y1,
            float halfThick,
            float z,
            int argb
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) {
            return;
        }
        float nx = (-dy / len) * halfThick;
        float ny = (dx / len) * halfThick;

        VertexConsumer vc = buffers.getBuffer(RenderType.textBackground());
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = LightTexture.FULL_BRIGHT;
        vc.addVertex(mat, x0 - nx, y0 - ny, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x0 + nx, y0 + ny, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1 + nx, y1 + ny, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1 - nx, y1 - ny, z).setColor(r, g, b, a).setLight(light);
    }

    private static void drawQuad(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x0,
            float y0,
            float x1,
            float y1,
            float z,
            int argb
    ) {
        VertexConsumer vc = buffers.getBuffer(RenderType.textBackground());
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = LightTexture.FULL_BRIGHT;
        vc.addVertex(mat, x0, y1, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1, y1, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1, y0, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x0, y0, z).setColor(r, g, b, a).setLight(light);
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
}
