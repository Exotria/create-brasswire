package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.screen.ScreenSpanManager;
import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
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
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Ultra-low-lag {@link BlockEntityRenderer} for {@link WireScreenBlockEntity}.
 *
 * <p>FPS protection layers:
 * <ol>
 *     <li>Zero per-frame string formatting or Component allocation (reads pre-cached {@link WireScreenLayout.ScreenSnapshot}).</li>
 *     <li>Sable-aware distance culling ({@code screenRenderDistance}, default 32 blocks).</li>
 *     <li>Back-face camera plane culling (skips screens facing away from the player).</li>
 *     <li>Hard per-frame rendered screen budget ({@code maxRenderedScreensPerFrame}, default 64).</li>
 * </ol>
 */
public final class WireScreenRenderer implements BlockEntityRenderer<WireScreenBlockEntity> {

    private static final float Z_BACKDROP = 0.02f;
    private static final float Z_FRAME = 0.04f;
    private static final float Z_FILL = 0.06f;
    private static final float Z_TEXT = 0.09f;

    private static int renderedThisFrame = 0;

    private final Font font;

    public WireScreenRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    public static void resetFrameBudget() {
        renderedThisFrame = 0;
    }

    @Override
    public int getViewDistance() {
        return BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? (int) Math.ceil(BrasswireConfig.CLIENT.screenRenderDistance.get())
                : 32;
    }

    @Override
    public AABB getRenderBoundingBox(WireScreenBlockEntity be) {
        if (be != null && !be.isSpanSlave() && (be.getSpanWidth() > 1 || be.getSpanHeight() > 1)) {
            return ScreenSpanManager.computeSpanBoundsAabb(
                    be.getBlockPos(),
                    be.getBlockState(),
                    be.getSpanWidth(),
                    be.getSpanHeight(),
                    be.getSpanTileCol(),
                    be.getSpanTileRow()
            );
        }
        return new AABB(be != null ? be.getBlockPos() : BlockPos.ZERO);
    }

    @Override
    public void render(
            WireScreenBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        if (be == null || be.isRemoved() || be.isSpanSlave()) {
            return;
        }
        int frameCap = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.maxRenderedScreensPerFrame.get()
                : 64;
        if (renderedThisFrame >= frameCap) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        AABB spanBounds = getRenderBoundingBox(be);
        Vec3 screenWorld = SableHelper.projectToGlobal(be.getLevel(), spanBounds.getCenter());
        double spanRadius = Math.sqrt(
                spanBounds.getXsize() * spanBounds.getXsize()
                        + spanBounds.getYsize() * spanBounds.getYsize()
                        + spanBounds.getZsize() * spanBounds.getZsize()
        ) * 0.5;
        double maxDist = (BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.screenRenderDistance.get()
                : 32.0) + spanRadius;
        if (camPos.distanceToSqr(screenWorld) > maxDist * maxDist) {
            return;
        }

        BlockState state = be.getBlockState();
        // Fast back-face cull for non-sublevel world blocks
        if (be.getLevel() != null && !SableHelper.isInSubLevel(be.getLevel(), be.getBlockPos())) {
            Vec3 normal = faceNormal(state);
            Vec3 toCam = camPos.subtract(screenWorld);
            if (toCam.x * normal.x + toCam.y * normal.y + toCam.z * normal.z < -0.15) {
                return;
            }
        }

        renderedThisFrame++;
        WireScreenLayout.ScreenSnapshot snap = be.getSnapshot();
        renderFaceContent(
                font, state, snap.resolvedMode(), snap,
                be.getSpanWidth(), be.getSpanHeight(), be.getSpanTileCol(), be.getSpanTileRow(),
                be.getConfig().scaleMode(),
                poseStack, bufferSource
        );
    }

    /**
     * Renders pre-formatted screen content onto the front 14x14 display area of a flush 2px panel.
     * Shared by both stationary {@link WireScreenRenderer} and moving contraption actors.
     */
    public static void renderFaceContent(
            Font font,
            BlockState state,
            WireScreenLayout.ScreenMode mode,
            WireScreenLayout.ScreenSnapshot snap,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        renderFaceContent(font, state, mode, snap, 1, 1, 0, 0,
                WireScreenLayout.DisplayScaleMode.SCALE_UP, poseStack, bufferSource);
    }

    public static void renderFaceContent(
            Font font,
            BlockState state,
            WireScreenLayout.ScreenMode mode,
            WireScreenLayout.ScreenSnapshot snap,
            int spanW,
            int spanH,
            int masterTileCol,
            int masterTileRow,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        renderFaceContent(font, state, mode, snap, spanW, spanH, masterTileCol, masterTileRow,
                WireScreenLayout.DisplayScaleMode.SCALE_UP, poseStack, bufferSource);
    }

    public static void renderFaceContent(
            Font font,
            BlockState state,
            WireScreenLayout.ScreenMode mode,
            WireScreenLayout.ScreenSnapshot snap,
            int spanW,
            int spanH,
            int masterTileCol,
            int masterTileRow,
            WireScreenLayout.DisplayScaleMode scaleMode,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        if (font == null || state == null || snap == null) {
            return;
        }
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return;
        }

        WireScreenLayout.DisplayScaleMode effScaleMode =
                scaleMode == null ? WireScreenLayout.DisplayScaleMode.SCALE_UP : scaleMode;
        WireScreenLayout.ScreenMode effMode = (mode == null || mode == WireScreenLayout.ScreenMode.AUTO)
                ? snap.resolvedMode()
                : mode;

        int rawAccentRgb = snap.accentRgb() & 0xFFFFFF;
        int effAccentRgb = snap.staleUnloaded()
                ? WireScreenLayout.desaturateForUnloaded(rawAccentRgb)
                : rawAccentRgb;
        int accent = effAccentRgb | 0xFF000000;
        int dimAccent = dimColor(effAccentRgb) | 0xFF000000;
        int fullBright = LightTexture.FULL_BRIGHT;

        poseStack.pushPose();
        alignToScreenFace(poseStack, state.getValue(AbstractWireBlock.FACE), state.getValue(AbstractWireBlock.FACING));

        // Constant virtual pixel scale across span sizes so Z-layer deltas stay crisp and identical
        float scale = (14.0f / 16.0f) / 120.0f;
        poseStack.scale(scale, -scale, scale);

        ScreenSpanLayout.VirtualCanvasRect rect = ScreenSpanLayout.computeVirtualCanvasRect(
                spanW, spanH, masterTileCol, masterTileRow, ScreenSpanLayout.ScaleMode.STRETCH
        );
        poseStack.translate(rect.originX(), rect.originY(), 0.0f);

        Matrix4f backdropMat = poseStack.last().pose();
        // Seamless dark CRT backdrop bridging interior bezels on multi-block spanned arrays
        drawFlatRect(bufferSource, backdropMat, 0, 0, rect.fullW(), rect.fullH(), Z_BACKDROP, 0xFF0A0F18);
        if (spanW > 1 || spanH > 1) {
            drawOutlineRect(bufferSource, backdropMat, 0.5f, 0.5f, rect.fullW() - 0.5f, rect.fullH() - 0.5f,
                    1.2f, Z_FRAME, 0xFF1E293B);
        }
        if (snap.staleUnloaded()) {
            drawDashedOutline(bufferSource, backdropMat, 2.0f, 2.0f, rect.fullW() - 2.0f, rect.fullH() - 2.0f,
                    1.6f, 6.0f, 4.0f, Z_FRAME, 0xFFD97706);
        }

        // Apply DisplayScaleMode transform and compute effective logical canvas size (canvasW x canvasH)
        float canvasW;
        float canvasH;
        switch (effScaleMode) {
            case NATIVE_DENSITY -> {
                canvasW = rect.fullW();
                canvasH = rect.fullH();
            }
            case FIT_SQUARE -> {
                float fit = Math.min(rect.fullW(), rect.fullH()) / 120.0f;
                float cxOff = (rect.fullW() - 120.0f * fit) * 0.5f;
                float cyOff = (rect.fullH() - 120.0f * fit) * 0.5f;
                poseStack.translate(cxOff, cyOff, 0.0f);
                poseStack.scale(fit, fit, 1.0f);
                canvasW = 120.0f;
                canvasH = 120.0f;
            }
            case SCALE_UP -> {
                float fit = Math.min(rect.fullW(), rect.fullH()) / 120.0f;
                poseStack.scale(fit, fit, 1.0f);
                canvasW = rect.fullW() / fit;
                canvasH = rect.fullH() / fit;
            }
            default -> {
                canvasW = 120.0f;
                canvasH = 120.0f;
            }
        }

        Matrix4f mat = poseStack.last().pose();
        float centerX = canvasW * 0.5f;
        float padX = 6.0f;
        float contentW = Math.max(24.0f, canvasW - padX * 2.0f);

        // Diegetic top-right status pill (UNLOADED or AUTO)
        float badgeReserve = 0.0f;
        if (snap.staleUnloaded()) {
            badgeReserve = drawStatusPill(font, "UNLOADED", canvasW - 4.0f, 4.0f, 0.62f,
                    0xFF451A03, 0xFFD97706, 0xFFFBBF24, poseStack, bufferSource, mat, fullBright);
        } else if (snap.autoBound()) {
            badgeReserve = drawStatusPill(font, "AUTO", canvasW - 4.0f, 4.0f, 0.68f,
                    0xFF1E293B, 0xFFD97706, 0xFFFBBF24, poseStack, bufferSource, mat, fullBright);
        }

        boolean hasHeader = !snap.header().isEmpty();
        if (hasHeader) {
            if (badgeReserve > 0.0f) {
                float maxHeaderW = Math.max(24.0f, canvasW - 8.0f - badgeReserve - 4.0f);
                drawFittedLeft(font, snap.header(), 5.0f, 6.0f, maxHeaderW, 1.0f, dimAccent, poseStack, bufferSource, fullBright);
            } else {
                drawCentered(font, snap.header(), centerX, 6.0f, contentW, 1.0f, dimAccent, poseStack, bufferSource, fullBright);
            }
            drawFlatRect(bufferSource, mat, 4.0f, 18.0f, canvasW - 4.0f, 19.5f, Z_FRAME, dimAccent);
        }

        switch (effMode) {
            case SINGLE_VALUE, AUTO -> {
                String main = snap.line1();
                int w = Math.max(1, font.width(main));
                float maxScale = hasHeader ? 2.6f : 3.2f;
                float textScale = Math.min(maxScale, (contentW) / w);
                float cy = hasHeader ? (19.5f + (canvasH - 19.5f) * (snap.line2().isEmpty() ? 0.50f : 0.40f))
                        : (canvasH * (snap.line2().isEmpty() ? 0.50f : 0.42f));
                drawCentered(font, main, centerX, cy - 4.5f * textScale, contentW, textScale, accent, poseStack, bufferSource, fullBright);
                if (!snap.line2().isEmpty()) {
                    drawCentered(font, snap.line2(), centerX, canvasH - 24.0f, contentW, 1.05f, 0xFF94A3B8, poseStack, bufferSource, fullBright);
                }
            }
            case DUAL_VALUE -> {
                float midY = hasHeader ? (19.5f + (canvasH - 19.5f) * 0.50f) : (canvasH * 0.50f);
                float y1 = hasHeader ? (19.5f + (midY - 19.5f) * 0.5f - 6.0f) : (midY * 0.5f - 7.0f);
                float y2 = midY + (canvasH - midY) * 0.5f - 6.0f;
                float s = hasHeader ? 1.45f : 1.65f;
                drawFittedLeft(font, snap.line1(), padX, y1, contentW, s, accent, poseStack, bufferSource, fullBright);
                drawFlatRect(bufferSource, mat, padX, midY - 0.6f, canvasW - padX, midY + 0.6f, Z_FRAME, 0xFF1E293B);
                drawFittedLeft(font, snap.line2(), padX, y2, contentW, s, accent, poseStack, bufferSource, fullBright);
            }
            case QUAD_TELEMETRY -> {
                float y0 = hasHeader ? 25.0f : (badgeReserve > 0.0f ? 18.0f : 12.0f);
                float availH = Math.max(40.0f, canvasH - y0 - 4.0f);
                float step = availH / 4.0f;
                float scaleMax = hasHeader ? 1.05f : 1.15f;
                drawFittedLeft(font, snap.line1(), padX, y0, contentW, scaleMax, accent, poseStack, bufferSource, fullBright);
                drawFittedLeft(font, snap.line2(), padX, y0 + step, contentW, scaleMax, accent, poseStack, bufferSource, fullBright);
                drawFittedLeft(font, snap.line3(), padX, y0 + step * 2.0f, contentW, scaleMax, accent, poseStack, bufferSource, fullBright);
                drawFittedLeft(font, snap.line4(), padX, y0 + step * 3.0f, contentW, scaleMax, accent, poseStack, bufferSource, fullBright);
            }
            case MULTI_GRID -> renderMultiGrid(font, snap.gridLines(), hasHeader || badgeReserve > 0.0f,
                    canvasW, canvasH, padX, accent, poseStack, bufferSource, mat, fullBright);
            case ANALOG_BAR -> {
                float valY = hasHeader ? 28.0f : 18.0f;
                float pctY = hasHeader ? 31.0f : 21.0f;
                float barTop = hasHeader ? (canvasH * 0.48f) : (canvasH * 0.40f);
                float barBot = hasHeader ? (canvasH * 0.69f) : (canvasH * 0.64f);
                float pctBoxW = 36.0f;
                drawFittedLeft(font, snap.line1(), padX, valY, Math.max(24.0f, contentW - pctBoxW - 4.0f), 1.45f, accent, poseStack, bufferSource, fullBright);
                drawFittedLeft(font, snap.line2(), canvasW - padX - pctBoxW, pctY, pctBoxW, 1.15f, 0xFFE2E8F0, poseStack, bufferSource, fullBright);
                // Bar background track + filled gauge
                drawFlatRect(bufferSource, mat, padX, barTop, canvasW - padX, barBot, Z_FRAME, 0xFF1E293B);
                float maxFillW = Math.max(0.0f, (canvasW - padX * 2.0f) - 4.0f);
                float fillW = (float) (maxFillW * Math.max(0.0, Math.min(1.0, snap.barFraction())));
                if (fillW > 0.5f) {
                    drawFlatRect(bufferSource, mat, padX + 2.0f, barTop + 2.0f, padX + 2.0f + fillW, barBot - 2.0f, Z_FILL, accent);
                }
                if (!snap.line3().isEmpty()) {
                    drawCentered(font, snap.line3(), centerX, Math.min(canvasH - 14.0f, barBot + 10.0f), contentW, 1.05f, 0xFF94A3B8, poseStack, bufferSource, fullBright);
                }
            }
        }

        poseStack.popPose();
    }

    private static void renderMultiGrid(
            Font font,
            List<String> gridLines,
            boolean hasTopBar,
            float canvasW,
            float canvasH,
            float padX,
            int accent,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat,
            int light
    ) {
        if (gridLines == null || gridLines.isEmpty()) {
            return;
        }
        int count = Math.min(WireScreenLayout.MAX_INPUT_CHANNELS, gridLines.size());
        int cols = canvasW >= 220.0f ? 3 : 2;
        int rows = Math.max(1, (count + cols - 1) / cols);
        float topY = hasTopBar ? 23.0f : 8.0f;
        float availH = Math.max(24.0f, canvasH - topY - 4.0f);
        float rowStep = availH / rows;
        float usableW = Math.max(24.0f, canvasW - padX * 2.0f);
        float colGutter = 4.0f;
        float colW = (usableW - colGutter * (cols - 1)) / cols;
        float maxScale = Math.min(0.95f, (rowStep - 1.5f) / 9.0f);
        if (maxScale < 0.35f) {
            maxScale = 0.35f;
        }

        for (int c = 1; c < cols; c++) {
            float divX = padX + c * colW + (c - 0.5f) * colGutter;
            drawFlatRect(buffers, mat, divX - 0.4f, topY, divX + 0.4f, canvasH - 4.0f, Z_FRAME, 0xFF1E293B);
        }

        for (int i = 0; i < count; i++) {
            int col = i % cols;
            int row = i / cols;
            float x = padX + col * (colW + colGutter);
            float y = topY + row * rowStep + Math.max(0.0f, (rowStep - 8.0f * maxScale) * 0.5f);
            drawFittedLeft(font, gridLines.get(i), x, y, colW - 1.0f, maxScale, accent, poseStack, buffers, light);
        }
    }

    private static float drawStatusPill(
            Font font,
            String text,
            float rightX,
            float topY,
            float textScale,
            int fillArgb,
            int borderArgb,
            int textArgb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat,
            int light
    ) {
        float textW = font.width(text) * textScale;
        float pillW = textW + 6.0f;
        float pillH = 9.0f;
        float x0 = rightX - pillW;
        drawFlatRect(buffers, mat, x0, topY, rightX, topY + pillH, Z_FILL, fillArgb);
        drawOutlineRect(buffers, mat, x0, topY, rightX, topY + pillH, 0.7f, Z_FILL + 0.01f, borderArgb);
        poseStack.pushPose();
        poseStack.translate(x0 + 3.0f, topY + (pillH - 7.0f * textScale) * 0.5f, Z_TEXT);
        poseStack.scale(textScale, textScale, 1.0f);
        font.drawInBatch(text, 0, 0, textArgb, false, poseStack.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        poseStack.popPose();
        return pillW;
    }

    public static boolean tryConsumeFrameBudget() {
        int frameCap = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.maxRenderedScreensPerFrame.get()
                : 64;
        if (renderedThisFrame >= frameCap) {
            return false;
        }
        renderedThisFrame++;
        return true;
    }

    public static void alignToScreenFace(PoseStack poseStack, AttachFace face, Direction facing) {
        alignToScreenFace(poseStack, face, facing, -0.371f);
    }

    public static void alignToScreenFace(PoseStack poseStack, AttachFace face, Direction facing, float frontSurfaceZ) {
        poseStack.translate(0.5, 0.5, 0.5);
        switch (face) {
            case FLOOR -> {
                float yRot = switch (facing) {
                    case SOUTH -> 180.0f;
                    case WEST -> 90.0f;
                    case EAST -> -90.0f;
                    default -> 0.0f;
                };
                poseStack.mulPose(Axis.YP.rotationDegrees(yRot));
                poseStack.mulPose(Axis.XP.rotationDegrees(-90.0f));
                poseStack.translate(0.0, 0.0, frontSurfaceZ);
            }
            case CEILING -> {
                float yRot = switch (facing) {
                    case SOUTH -> 0.0f;
                    case WEST -> -90.0f;
                    case EAST -> 90.0f;
                    default -> 180.0f;
                };
                poseStack.mulPose(Axis.YP.rotationDegrees(yRot));
                poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
                poseStack.translate(0.0, 0.0, frontSurfaceZ);
            }
            case WALL -> {
                float yRot = switch (facing) {
                    case NORTH -> 180.0f;
                    case WEST -> -90.0f;
                    case EAST -> 90.0f;
                    default -> 0.0f; // SOUTH
                };
                poseStack.mulPose(Axis.YP.rotationDegrees(yRot));
                // Panel sits 2px (0.125) from back wall => front surface is at z = -0.5 + 0.125 = -0.375
                poseStack.translate(0.0, 0.0, frontSurfaceZ);
            }
        }
    }

    static Vec3 faceNormal(BlockState state) {
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return new Vec3(0, 1, 0);
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == AttachFace.FLOOR) return new Vec3(0, 1, 0);
        if (face == AttachFace.CEILING) return new Vec3(0, -1, 0);
        Direction d = state.getValue(AbstractWireBlock.FACING);
        return new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    private static void drawCentered(
            Font font,
            String text,
            float centerX,
            float y,
            float maxWidth,
            float maxScale,
            int argb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int light
    ) {
        if (text == null || text.isEmpty()) return;
        int w = Math.max(1, font.width(text));
        float scale = Math.min(maxScale, maxWidth / w);
        poseStack.pushPose();
        poseStack.translate(centerX, y, Z_TEXT);
        poseStack.scale(scale, scale, 1.0f);
        float halfW = w * 0.5f;
        font.drawInBatch(text, -halfW, 0, argb, false, poseStack.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        poseStack.popPose();
    }

    private static void drawFittedLeft(
            Font font,
            String text,
            float x,
            float y,
            float maxWidth,
            float maxScale,
            int argb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int light
    ) {
        if (text == null || text.isEmpty()) return;
        int w = Math.max(1, font.width(text));
        float scale = Math.min(maxScale, maxWidth / w);
        poseStack.pushPose();
        poseStack.translate(x, y, Z_TEXT);
        poseStack.scale(scale, scale, 1.0f);
        font.drawInBatch(text, 0, 0, argb, false, poseStack.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        poseStack.popPose();
    }

    private static void drawFlatRect(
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

    private static void drawOutlineRect(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x0,
            float y0,
            float x1,
            float y1,
            float thickness,
            float z,
            int argb
    ) {
        drawFlatRect(buffers, mat, x0, y0, x1, y0 + thickness, z, argb);
        drawFlatRect(buffers, mat, x0, y1 - thickness, x1, y1, z, argb);
        drawFlatRect(buffers, mat, x0, y0 + thickness, x0 + thickness, y1 - thickness, z, argb);
        drawFlatRect(buffers, mat, x1 - thickness, y0 + thickness, x1, y1 - thickness, z, argb);
    }

    private static void drawDashedOutline(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x0,
            float y0,
            float x1,
            float y1,
            float thickness,
            float dashLen,
            float gapLen,
            float z,
            int argb
    ) {
        float step = dashLen + gapLen;
        for (float x = x0; x < x1; x += step) {
            float segEnd = Math.min(x1, x + dashLen);
            drawFlatRect(buffers, mat, x, y0, segEnd, y0 + thickness, z, argb);
            drawFlatRect(buffers, mat, x, y1 - thickness, segEnd, y1, z, argb);
        }
        for (float y = y0; y < y1; y += step) {
            float segEnd = Math.min(y1, y + dashLen);
            drawFlatRect(buffers, mat, x0, y, x0 + thickness, segEnd, z, argb);
            drawFlatRect(buffers, mat, x1 - thickness, y, x1, segEnd, z, argb);
        }
    }

    private static int dimColor(int rgb) {
        int r = (((rgb >> 16) & 0xFF) * 180) / 255;
        int g = (((rgb >> 8) & 0xFF) * 180) / 255;
        int b = ((rgb & 0xFF) * 180) / 255;
        return (r << 16) | (g << 8) | b;
    }
}
