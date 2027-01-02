package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.screen.ScreenSpanManager;
import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout;
import com.exotria.createbrasswire.core.screen.WireScreenAnnunciator;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.screen.WireScreenManifestBoard;
import com.exotria.createbrasswire.core.screen.WireScreenOscilloscope;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Ultra-low-lag {@link BlockEntityRenderer} for {@link WireScreenBlockEntity}.
 *
 * <p>FPS protection layers:
 * <ol>
 *     <li>Zero per-frame string formatting for standard modes (reads pre-cached {@link WireScreenLayout.ScreenSnapshot}).</li>
 *     <li>Sable-aware distance culling ({@code screenRenderDistance}, default 32 blocks; icons capped at {@code <= 48}).</li>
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
        double camDistSqr = camPos.distanceToSqr(screenWorld);
        if (camDistSqr > maxDist * maxDist) {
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
        WireScreenOscilloscope scopeBuf = (snap.resolvedMode() == WireScreenLayout.ScreenMode.OSCILLOSCOPE && be.getLevel() != null)
                ? be.sampleClientOscilloscope(be.getLevel().getGameTime())
                : null;
        WireScreenLayout.ScreenConfig cfg = be.getConfig();
        long gameTime = be.getLevel() != null ? be.getLevel().getGameTime() : 0L;
        renderFaceContent(
                font, state, snap.resolvedMode(), snap,
                be.getSpanWidth(), be.getSpanHeight(), be.getSpanTileCol(), be.getSpanTileRow(),
                cfg.scaleMode(),
                scopeBuf, cfg.scopeAutoRange(), cfg.barMin(), cfg.barMax(),
                be.getLevel(), camDistSqr,
                cfg.theme(), gameTime,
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
                WireScreenLayout.DisplayScaleMode.SCALE_UP, null, true, 0.0, 100.0, null, 0.0,
                WireScreenLayout.PhosphorTheme.AMBER, 0L, poseStack, bufferSource);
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
                WireScreenLayout.DisplayScaleMode.SCALE_UP, null, true, 0.0, 100.0, null, 0.0,
                WireScreenLayout.PhosphorTheme.AMBER, 0L, poseStack, bufferSource);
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
        renderFaceContent(font, state, mode, snap, spanW, spanH, masterTileCol, masterTileRow,
                scaleMode, null, true, 0.0, 100.0, null, 0.0,
                WireScreenLayout.PhosphorTheme.AMBER, 0L, poseStack, bufferSource);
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
            @Nullable WireScreenOscilloscope scopeBuf,
            boolean scopeAutoRange,
            double manualMin,
            double manualMax,
            @Nullable Level level,
            double camDistSqr,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        renderFaceContent(font, state, mode, snap, spanW, spanH, masterTileCol, masterTileRow,
                scaleMode, scopeBuf, scopeAutoRange, manualMin, manualMax, level, camDistSqr,
                WireScreenLayout.PhosphorTheme.AMBER, 0L, poseStack, bufferSource);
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
            @Nullable WireScreenOscilloscope scopeBuf,
            boolean scopeAutoRange,
            double manualMin,
            double manualMax,
            @Nullable Level level,
            double camDistSqr,
            WireScreenLayout.PhosphorTheme theme,
            long gameTime,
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
                boolean hasIcon = !snap.primaryIconToken().isEmpty();
                if (hasIcon) {
                    float iconSize = hasHeader ? 26.0f : 32.0f;
                    float iconY = hasHeader ? 26.0f : 18.0f;
                    ScreenIconRenderer.drawIconToken(snap.primaryIconToken(),
                            centerX - iconSize * 0.5f, iconY, iconSize, Z_FILL + 0.02f,
                            poseStack, bufferSource, level, camDistSqr);
                    String main = snap.line1();
                    int w = Math.max(1, font.width(main));
                    float textScale = Math.min(1.65f, contentW / w);
                    drawCentered(font, main, centerX, iconY + iconSize + 8.0f, contentW, textScale, accent, poseStack, bufferSource, fullBright);
                    if (!snap.line2().isEmpty()) {
                        drawCentered(font, snap.line2(), centerX, canvasH - 20.0f, contentW, 1.0f, 0xFF94A3B8, poseStack, bufferSource, fullBright);
                    }
                } else {
                    String main = snap.line1();
                    int w = Math.max(1, font.width(main));
                    float maxScale = hasHeader ? 2.6f : 3.2f;
                    float textScale = Math.min(maxScale, contentW / w);
                    float cy = hasHeader ? (19.5f + (canvasH - 19.5f) * (snap.line2().isEmpty() ? 0.50f : 0.40f))
                            : (canvasH * (snap.line2().isEmpty() ? 0.50f : 0.42f));
                    drawCentered(font, main, centerX, cy - 4.5f * textScale, contentW, textScale, accent, poseStack, bufferSource, fullBright);
                    if (!snap.line2().isEmpty()) {
                        drawCentered(font, snap.line2(), centerX, canvasH - 24.0f, contentW, 1.05f, 0xFF94A3B8, poseStack, bufferSource, fullBright);
                    }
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
            case OSCILLOSCOPE -> renderOscilloscope(font, snap.scopeSample(), scopeBuf, scopeAutoRange, manualMin, manualMax,
                    hasHeader || badgeReserve > 0.0f, canvasW, canvasH, padX, poseStack, bufferSource, mat, fullBright, snap.staleUnloaded());
            case MANIFEST_BOARD -> renderManifestBoard(font, snap.manifestBoard(), hasHeader || badgeReserve > 0.0f,
                    canvasW, canvasH, padX, accent, poseStack, bufferSource, mat, level, camDistSqr, fullBright);
            case ANNUNCIATOR_GRID -> renderAnnunciatorGrid(font, snap.annunciator(), theme,
                    hasHeader || badgeReserve > 0.0f, snap.staleUnloaded(), gameTime,
                    canvasW, canvasH, padX, poseStack, bufferSource, mat, fullBright);
            case EVENT_LOG, BOOK_MANUAL -> {
                float y = hasHeader || badgeReserve > 0.0f ? 24.0f : 10.0f;
                int rowIdx = 0;
                for (String ln : snap.gridLines()) {
                    if (y > canvasH - 10.0f) break;
                    int col = ln.startsWith("[CRIT]") ? 0xFFF87171
                            : (ln.startsWith("[WARN]") ? 0xFFFBBF24 : (rowIdx == 0 ? accent : 0xFFE2E8F0));
                    drawFittedLeft(font, ln, padX, y, contentW, 0.85f, col, poseStack, bufferSource, fullBright);
                    y += 14.0f;
                    rowIdx++;
                }
            }
            case BARGRAPH_BANK -> {
                List<String> bars = snap.gridLines();
                int count = Math.max(1, bars.size());
                float topY = hasHeader || badgeReserve > 0.0f ? 24.0f : 10.0f;
                float botY = canvasH - 16.0f;
                float slotW = contentW / count;
                for (int i = 0; i < bars.size(); i++) {
                    String[] parts = bars.get(i).split("\\|", 2);
                    String lbl = parts.length > 0 ? parts[0] : ("B" + (i + 1));
                    float frac = 0.0f;
                    try {
                        if (parts.length > 1) frac = Float.parseFloat(parts[1]);
                    } catch (NumberFormatException ignored) {}
                    float bx0 = padX + i * slotW + 2.0f;
                    float bx1 = bx0 + Math.max(4.0f, slotW - 4.0f);
                    drawFlatRect(bufferSource, mat, bx0, topY, bx1, botY, Z_FRAME, 0xFF1E293B);
                    float fh = Math.max(1.0f, (botY - topY - 2.0f) * Math.max(0.0f, Math.min(1.0f, frac)));
                    drawFlatRect(bufferSource, mat, bx0 + 1.0f, botY - 1.0f - fh, bx1 - 1.0f, botY - 1.0f, Z_FILL, accent);
                    drawCentered(font, lbl, (bx0 + bx1) * 0.5f, botY + 3.0f, slotW, 0.7f, 0xFFCBD5E1, poseStack, bufferSource, fullBright);
                }
            }
            case PRIMARY_FLIGHT -> {
                float topY = hasHeader || badgeReserve > 0.0f ? 24.0f : 10.0f;
                float boxBot = canvasH - 28.0f;
                float horizonY = topY + (float) ((boxBot - topY) * Math.max(0.1, Math.min(0.9, snap.barFraction())));
                drawFlatRect(bufferSource, mat, padX, topY, canvasW - padX, horizonY, Z_FRAME, 0xFF0C4A6E);
                drawFlatRect(bufferSource, mat, padX, horizonY, canvasW - padX, boxBot, Z_FRAME, 0xFF5C3A1E);
                drawFlatRect(bufferSource, mat, padX, horizonY - 0.8f, canvasW - padX, horizonY + 0.8f, Z_FILL, 0xFFFFFFFF);
                drawCentered(font, snap.line1(), centerX, topY + 6.0f, contentW, 0.9f, accent, poseStack, bufferSource, fullBright);
                drawCentered(font, snap.line2(), centerX, boxBot + 4.0f, contentW, 0.85f, 0xFFE2E8F0, poseStack, bufferSource, fullBright);
                drawCentered(font, snap.line3(), centerX, boxBot + 15.0f, contentW, 0.8f, 0xFF94A3B8, poseStack, bufferSource, fullBright);
            }
            case TACTICAL_RADAR -> {
                float topY = hasHeader || badgeReserve > 0.0f ? 24.0f : 10.0f;
                float botY = canvasH - 10.0f;
                float rW = canvasW - padX * 2.0f;
                float rH = Math.max(20.0f, botY - topY);
                drawFlatRect(bufferSource, mat, padX, topY, canvasW - padX, botY, Z_FRAME, 0xFF0B1F1A);
                drawFlatRect(bufferSource, mat, padX, topY + rH * 0.5f - 0.4f, canvasW - padX, topY + rH * 0.5f + 0.4f, Z_FILL, 0xFF1E3A32);
                drawFlatRect(bufferSource, mat, padX + rW * 0.5f - 0.4f, topY, padX + rW * 0.5f + 0.4f, botY, Z_FILL, 0xFF1E3A32);
                for (String raw : snap.gridLines()) {
                    String[] parts = raw.split("\\|", 6);
                    if (parts.length < 5) continue;
                    try {
                        float px = padX + Float.parseFloat(parts[1]) * rW;
                        float py = topY + Float.parseFloat(parts[2]) * rH;
                        drawFlatRect(bufferSource, mat, px - 2.0f, py - 2.0f, px + 2.0f, py + 2.0f, Z_FILL, accent);
                        if (parts.length >= 6 && !parts[5].isEmpty()) {
                            drawFittedLeft(font, parts[5], px + 3.0f, py - 3.0f, 36.0f, 0.65f, 0xFFE2E8F0, poseStack, bufferSource, fullBright);
                        }
                    } catch (NumberFormatException ignored) {}
                }
            }
            case PIXEL_MATRIX -> {
                float topY = hasHeader || badgeReserve > 0.0f ? 24.0f : 10.0f;
                float side = Math.min(contentW, canvasH - topY - 8.0f);
                float startX = centerX - side * 0.5f;
                float cell = side / 8.0f;
                List<String> rows = snap.gridLines();
                for (int r = 0; r < 8 && r < rows.size(); r++) {
                    int mask = 0;
                    try { mask = Integer.parseInt(rows.get(r)); } catch (NumberFormatException ignored) {}
                    for (int c = 0; c < 8; c++) {
                        boolean lit = ((mask >> (7 - c)) & 1) != 0;
                        float x0 = startX + c * cell + 0.8f;
                        float y0 = topY + r * cell + 0.8f;
                        drawFlatRect(bufferSource, mat, x0, y0, x0 + cell - 1.6f, y0 + cell - 1.6f,
                                lit ? Z_FILL : Z_FRAME, lit ? accent : 0xFF1A1E26);
                    }
                }
            }
        }

        poseStack.popPose();
    }

    private static void renderAnnunciatorGrid(
            Font font,
            WireScreenAnnunciator.AnnunciatorSnapshot ann,
            WireScreenLayout.PhosphorTheme theme,
            boolean hasTopBar,
            boolean staleUnloaded,
            long gameTime,
            float canvasW,
            float canvasH,
            float padX,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat,
            int light
    ) {
        int totalTiles = ann.isEmpty() ? WireScreenAnnunciator.MIN_TILES : ann.totalTiles();
        float topY = hasTopBar ? 23.0f : 6.0f;

        // Subtle client-only border pulse (~1.5 Hz) for active faults on RED/AMBER/WHITE panels
        boolean pulseAlert = !staleUnloaded && ann.anyAlarm()
                && (theme == WireScreenLayout.PhosphorTheme.RED
                || theme == WireScreenLayout.PhosphorTheme.AMBER
                || theme == WireScreenLayout.PhosphorTheme.WHITE);
        boolean pulseHigh = pulseAlert && ((gameTime / 7L) % 2L == 0L);

        // Master caution bar along the very bottom when at least one alarm is active
        float footerReserve = 12.0f;
        float gridAreaH = Math.max(24.0f, canvasH - topY - footerReserve - 4.0f);
        WireScreenAnnunciator.TileGridMetrics effGrid =
                WireScreenAnnunciator.computeGridMetrics(canvasW, topY + gridAreaH + 4.0f, topY, padX, totalTiles);

        int drawCount = effGrid.cols() * effGrid.rows();
        for (int i = 0; i < drawCount; i++) {
            boolean active = i < ann.tiles().size() && ann.tiles().get(i).active();
            String label = i < ann.tiles().size() ? ann.tiles().get(i).label() : ("F" + (i + 1));
            WireScreenAnnunciator.TilePalette pal =
                    WireScreenAnnunciator.resolvePalette(theme, active, staleUnloaded);

            float x0 = effGrid.cellX(i);
            float y0 = effGrid.cellY(i);
            float x1 = x0 + effGrid.cellW();
            float y1 = y0 + effGrid.cellH();

            drawFlatRect(buffers, mat, x0, y0, x1, y1, Z_FILL, pal.fillArgb());
            int borderCol = (active && pulseHigh) ? 0xFFFFFFFF : pal.borderArgb();
            drawOutlineRect(buffers, mat, x0, y0, x1, y1, active ? 1.1f : 0.7f, Z_FILL + 0.01f, borderCol);

            float textMaxW = Math.max(6.0f, effGrid.cellW() - 3.0f);
            float textMaxScale = Math.min(0.85f, Math.max(0.32f, (effGrid.cellH() - 3.0f) / 9.0f));
            float textY = y0 + (effGrid.cellH() - 7.5f * textMaxScale) * 0.5f;
            drawCentered(font, label, (x0 + x1) * 0.5f, textY, textMaxW, textMaxScale,
                    pal.textArgb(), poseStack, buffers, light);
        }

        // Compact status strip below the tile grid (AnyAlarm summary + optional hex bitmask)
        float barY = topY + gridAreaH + 2.0f;
        WireScreenAnnunciator.TilePalette barPal =
                WireScreenAnnunciator.resolvePalette(theme, ann.anyAlarm(), staleUnloaded);
        drawFlatRect(buffers, mat, padX, barY, canvasW - padX, barY + footerReserve - 1.5f, Z_FILL, barPal.fillArgb());
        drawOutlineRect(buffers, mat, padX, barY, canvasW - padX, barY + footerReserve - 1.5f,
                0.7f, Z_FILL + 0.01f, barPal.borderArgb());
        String stripText = ann.bitmaskMode()
                ? (ann.summaryText() + " · " + String.format(Locale.ROOT, "0x%04X", ann.rawBitmask()))
                : ann.summaryText();
        drawCentered(font, stripText, canvasW * 0.5f, barY + 2.0f,
                Math.max(20.0f, canvasW - padX * 2.0f - 4.0f), 0.72f, barPal.textArgb(),
                poseStack, buffers, light);
    }

    private static void renderOscilloscope(
            Font font,
            WireScreenOscilloscope.ScopeSample sample,
            @Nullable WireScreenOscilloscope scopeBuf,
            boolean autoRange,
            double manualMin,
            double manualMax,
            boolean hasTopBar,
            float canvasW,
            float canvasH,
            float padX,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat,
            int light,
            boolean stale
    ) {
        float topY = hasTopBar ? 23.0f : 6.0f;
        float legendH = 14.0f;
        float plotX0 = padX;
        float plotX1 = canvasW - padX;
        float plotY0 = topY;
        float plotY1 = Math.max(plotY0 + 24.0f, canvasH - legendH - 4.0f);
        float plotW = Math.max(16.0f, plotX1 - plotX0);
        float plotH = Math.max(16.0f, plotY1 - plotY0);

        // Dark phosphor CRT tube backdrop & border
        drawFlatRect(buffers, mat, plotX0, plotY0, plotX1, plotY1, Z_FRAME - 0.005f, 0xFF041012);
        drawOutlineRect(buffers, mat, plotX0, plotY0, plotX1, plotY1, 1.0f, Z_FRAME, 0xCC22D3EE);

        // 4x4 graticule grid
        for (int div = 1; div <= 3; div++) {
            float gx = plotX0 + (plotW * div) / 4.0f;
            float gy = plotY0 + (plotH * div) / 4.0f;
            int lineCol = (div == 2) ? 0x4422D3EE : 0x2222D3EE;
            drawFlatRect(buffers, mat, gx - 0.35f, plotY0 + 1.0f, gx + 0.35f, plotY1 - 1.0f, Z_FRAME, lineCol);
            drawFlatRect(buffers, mat, plotX0 + 1.0f, gy - 0.35f, plotX1 - 1.0f, gy + 0.35f, Z_FRAME, lineCol);
        }

        WireScreenOscilloscope.YRange range = scopeBuf != null
                ? scopeBuf.computeRange(autoRange, manualMin, manualMax, sample)
                : new WireScreenOscilloscope().computeRange(autoRange, manualMin, manualMax, sample);

        // Faint green target amplitude band (Resonant Calibrator / Decoder tuning)
        if (sample.hasTargetBand()) {
            float nLo = WireScreenOscilloscope.normalizeY(sample.targetMin(), range);
            float nHi = WireScreenOscilloscope.normalizeY(sample.targetMax(), range);
            float yBandBot = plotY1 - 2.0f - nLo * (plotH - 4.0f);
            float yBandTop = plotY1 - 2.0f - nHi * (plotH - 4.0f);
            if (yBandTop > yBandBot) {
                float t = yBandTop;
                yBandTop = yBandBot;
                yBandBot = t;
            }
            drawFlatRect(buffers, mat, plotX0 + 1.0f, yBandTop, plotX1 - 1.0f, yBandBot, Z_FRAME + 0.005f, 0x3822C55E);
            drawFlatRect(buffers, mat, plotX0 + 1.0f, yBandTop, plotX1 - 1.0f, yBandTop + 0.7f, Z_FRAME + 0.006f, 0xAA4ADE80);
            drawFlatRect(buffers, mat, plotX0 + 1.0f, yBandBot - 0.7f, plotX1 - 1.0f, yBandBot, Z_FRAME + 0.006f, 0xAA4ADE80);
        }

        int channels = sample.channelCount();
        int sampleCount = scopeBuf != null ? scopeBuf.size() : 0;

        for (int ch = 0; ch < channels; ch++) {
            int rawRgb = WireScreenOscilloscope.channelColorRgb(ch);
            int rgb = stale ? WireScreenLayout.desaturateForUnloaded(rawRgb) : rawRgb;
            int coreArgb = 0xFF000000 | rgb;
            int glowArgb = 0x44000000 | rgb;
            float zTrace = Z_FILL + ch * 0.004f;

            if (sampleCount >= 2) {
                int cap = WireScreenOscilloscope.CAPACITY;
                float prevX = plotX0 + 2.0f;
                float prevY = plotY1 - 2.0f - WireScreenOscilloscope.normalizeY(scopeBuf.getSample(ch, 0), range) * (plotH - 4.0f);
                for (int i = 1; i < sampleCount; i++) {
                    float t = (float) i / Math.max(1, cap - 1);
                    float curX = plotX0 + 2.0f + t * (plotW - 4.0f);
                    float curY = plotY1 - 2.0f - WireScreenOscilloscope.normalizeY(scopeBuf.getSample(ch, i), range) * (plotH - 4.0f);
                    drawLineSegment(buffers, mat, prevX, prevY, curX, curY, 1.9f, zTrace, glowArgb);
                    drawLineSegment(buffers, mat, prevX, prevY, curX, curY, 0.95f, zTrace + 0.002f, coreArgb);
                    prevX = curX;
                    prevY = curY;
                }
                drawFlatRect(buffers, mat, prevX - 1.6f, prevY - 1.6f, prevX + 1.6f, prevY + 1.6f, Z_FILL + 0.02f, coreArgb);
            } else {
                // Single live flat trace line for contraptions or first-frame renders
                float norm = WireScreenOscilloscope.normalizeY(sample.valueOf(ch), range);
                float lineY = plotY1 - 2.0f - norm * (plotH - 4.0f);
                drawFlatRect(buffers, mat, plotX0 + 2.0f, lineY - 0.6f, plotX1 - 2.0f, lineY + 0.6f, zTrace, coreArgb);
            }
        }

        // Trigger threshold horizontal line & captured-edge vertical marker
        if (scopeBuf != null && scopeBuf.triggerMode() != WireScreenOscilloscope.TriggerMode.FREE_RUN) {
            float trigNorm = WireScreenOscilloscope.normalizeY(scopeBuf.triggerThreshold(), range);
            float trigY = plotY1 - 2.0f - trigNorm * (plotH - 4.0f);
            float dashW = 4.0f;
            for (float x = plotX0 + 2.0f; x < plotX1 - 2.0f; x += dashW * 2.0f) {
                float xEnd = Math.min(plotX1 - 2.0f, x + dashW);
                drawFlatRect(buffers, mat, x, trigY - 0.35f, xEnd, trigY + 0.35f, Z_FRAME + 0.008f, 0xCCF59E0B);
            }
            int trigIdx = scopeBuf.triggerSampleIndex();
            if (trigIdx >= 0 && trigIdx < scopeBuf.size()) {
                float tNorm = (float) trigIdx / Math.max(1, WireScreenOscilloscope.CAPACITY - 1);
                float trigX = plotX0 + 2.0f + tNorm * (plotW - 4.0f);
                drawFlatRect(buffers, mat, trigX - 0.45f, plotY0 + 1.0f, trigX + 0.45f, plotY1 - 1.0f, Z_FRAME + 0.009f, 0xCCFBBF24);
            }
        }

        // Top-left compact Y-range readout
        String rangeTxt = String.format(Locale.ROOT, "[%.1f..%.1f]", range.min(), range.max());
        drawFittedLeft(font, rangeTxt, plotX0 + 2.5f, plotY0 + 2.0f, plotW * 0.55f, 0.58f, 0xCC94A3B8, poseStack, buffers, light);

        // Top-right SignalClarity or Single-Shot Trigger / HOLD badge
        if (scopeBuf != null && (scopeBuf.isFrozen() || scopeBuf.triggerMode() != WireScreenOscilloscope.TriggerMode.FREE_RUN)) {
            String badgeTxt;
            int badgeCol;
            if (scopeBuf.isFrozen()) {
                badgeTxt = "HOLD";
                badgeCol = 0xFFFBBF24;
            } else if (scopeBuf.triggerState() == WireScreenOscilloscope.TriggerState.CAPTURING) {
                badgeTxt = "TRIG!";
                badgeCol = 0xFF38BDF8;
            } else {
                badgeTxt = scopeBuf.triggerMode() == WireScreenOscilloscope.TriggerMode.FALLING ? "ARM ↓" : "ARM ↑";
                badgeCol = 0xFFF59E0B;
            }
            drawStatusPill(font, badgeTxt, plotX1 - 2.0f, plotY0 + 1.8f, 0.52f,
                    0xDD0B1220, badgeCol, badgeCol, poseStack, buffers, mat, light);
        } else if (sample.hasClarity()) {
            int pct = (int) Math.round(sample.signalClarity() * 100.0);
            int cRgb = WireScreenOscilloscope.clarityColorRgb(sample.signalClarity());
            String cText = pct + "% " + WireScreenOscilloscope.clarityBadge(sample.signalClarity());
            drawStatusPill(font, cText, plotX1 - 2.0f, plotY0 + 1.8f, 0.52f,
                    0xDD0B1220, 0xFF000000 | cRgb, 0xFF000000 | cRgb, poseStack, buffers, mat, light);
        }

        // Bottom channel legend strip
        float legY = plotY1 + 3.0f;
        float legColW = (plotW - (channels - 1) * 3.0f) / channels;
        for (int ch = 0; ch < channels; ch++) {
            int rawRgb = WireScreenOscilloscope.channelColorRgb(ch);
            int rgb = stale ? WireScreenLayout.desaturateForUnloaded(rawRgb) : rawRgb;
            String txt = String.format(Locale.ROOT, "%s:%.1f", sample.labelOf(ch), sample.valueOf(ch));
            float lx = plotX0 + ch * (legColW + 3.0f);
            drawFittedLeft(font, txt, lx, legY, legColW, 0.72f, 0xFF000000 | rgb, poseStack, buffers, light);
        }
    }

    private static void renderManifestBoard(
            Font font,
            WireScreenManifestBoard.ManifestBoardSnapshot board,
            boolean hasTopBar,
            float canvasW,
            float canvasH,
            float padX,
            int accent,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat,
            @Nullable Level level,
            double camDistSqr,
            int light
    ) {
        if (board == null || board.isEmpty()) {
            drawCentered(font, "Wire Manifest / Stock", canvasW * 0.5f, canvasH * 0.48f,
                    canvasW - padX * 2.0f, 0.95f, 0xFF94A3B8, poseStack, buffers, light);
            return;
        }

        // Summary overall progress bar above rows
        float barY0 = hasTopBar ? 21.5f : 5.5f;
        float barH = 9.0f;
        int pct = (int) Math.round(board.overallProgress() * 100.0);
        int barFillColor = board.allComplete() ? 0xFF22C55E : accent;
        drawFlatRect(buffers, mat, padX, barY0, canvasW - padX, barY0 + barH, Z_FRAME, 0xFF1E293B);
        float maxBarW = Math.max(0.0f, (canvasW - padX * 2.0f) - 2.0f);
        float fillW = (float) (maxBarW * Math.max(0.0, Math.min(1.0, board.overallProgress())));
        if (fillW > 0.5f) {
            drawFlatRect(buffers, mat, padX + 1.0f, barY0 + 1.0f, padX + 1.0f + fillW, barY0 + barH - 1.0f, Z_FILL, barFillColor);
        }
        String summaryTxt = board.completedRows() + "/" + board.totalRows() + " (" + pct + "%)";
        float rawSummaryW = Math.max(1.0f, font.width(summaryTxt));
        float effSummaryScale = Math.min(0.65f, maxBarW / rawSummaryW);
        float pillHalfW = Math.min(maxBarW * 0.5f, (rawSummaryW * effSummaryScale) * 0.5f + 2.5f);
        float barCenterX = canvasW * 0.5f;
        drawFlatRect(buffers, mat, barCenterX - pillHalfW, barY0 + 1.1f, barCenterX + pillHalfW, barY0 + barH - 1.1f,
                Z_FILL + 0.012f, 0xE6090F1A);
        drawCentered(font, summaryTxt, barCenterX, barY0 + 1.7f, maxBarW, 0.65f, 0xFFF8FAFC, poseStack, buffers, light);

        WireScreenManifestBoard.BoardGridMetrics m = WireScreenManifestBoard.computeGridMetrics(
                canvasW, canvasH, hasTopBar, board.rows().size()
        );

        float gutter = 4.0f;
        if (m.cols() > 1) {
            float divX = padX + m.colW() + gutter * 0.5f;
            drawFlatRect(buffers, mat, divX - 0.35f, m.topY(), divX + 0.35f, canvasH - 4.0f, Z_FRAME, 0xFF1E293B);
        }

        float iconSize = Math.min(12.0f, Math.max(8.0f, m.rowH() - 3.0f));
        for (int i = 0; i < m.visibleCount(); i++) {
            WireScreenManifestBoard.ManifestRowEntry row = board.rows().get(i);
            int col = i % m.cols();
            int r = i / m.cols();
            float rx = padX + col * (m.colW() + gutter);
            float ry = m.topY() + r * m.rowH();

            int rowBg = (r % 2 == 0) ? 0x66111827 : 0x440F172A;
            drawFlatRect(buffers, mat, rx, ry, rx + m.colW(), ry + m.rowH() - 1.0f, Z_FRAME - 0.004f, rowBg);

            float iconX = rx + 1.5f;
            float iconY = ry + (m.rowH() - 2.0f - iconSize) * 0.5f;
            ScreenIconRenderer.drawMatchSpecIcon(row.spec(), iconX, iconY, iconSize, Z_FILL + 0.01f,
                    poseStack, buffers, level, camDistSqr);

            String countTxt = row.compactCount();
            String badge = row.statusTag();
            String rightTxt = badge.isEmpty() ? countTxt : (countTxt + " " + badge);
            float rightScale = 0.58f;
            float rightW = font.width(rightTxt) * rightScale;
            int rightCol = row.isSatisfied() ? 0xFF4ADE80 : (row.crafting() ? 0xFF38BDF8 : (row.craftable() ? 0xFFFBBF24 : 0xFFE2E8F0));
            drawFittedLeft(font, rightTxt, rx + m.colW() - rightW - 2.0f, ry + (m.rowH() - 6.0f) * 0.42f,
                    Math.max(16.0f, rightW + 1.0f), rightScale, rightCol, poseStack, buffers, light);

            float nameX = iconX + iconSize + 2.5f;
            float maxNameW = Math.max(14.0f, m.colW() - (nameX - rx) - rightW - 4.5f);
            int maxChars = Math.max(4, (int) (maxNameW / 3.4f));
            int nameCol = row.spec().isTag() ? 0xFFFCD34D : 0xFFE2E8F0;
            drawFittedLeft(font, row.shortName(maxChars), nameX, ry + (m.rowH() - 6.0f) * 0.42f,
                    maxNameW, 0.62f, nameCol, poseStack, buffers, light);

            // Thin row completion progress bar along bottom edge
            float pW = Math.max(0.0f, (m.colW() - 2.0f) * (float) row.rowProgress());
            drawFlatRect(buffers, mat, rx + 1.0f, ry + m.rowH() - 2.6f, rx + m.colW() - 1.0f, ry + m.rowH() - 1.2f, Z_FRAME, 0xFF1E293B);
            if (pW > 0.5f) {
                drawFlatRect(buffers, mat, rx + 1.0f, ry + m.rowH() - 2.6f, rx + 1.0f + pW, ry + m.rowH() - 1.2f, Z_FILL,
                        row.isSatisfied() ? 0xFF22C55E : (row.crafting() ? 0xFF38BDF8 : 0xFFD97706));
            }
        }

        if (m.overflowCount() > 0) {
            drawCentered(font, "+" + m.overflowCount() + " more", canvasW * 0.5f, canvasH - 10.0f,
                    canvasW - padX * 2.0f, 0.62f, 0xFF94A3B8, poseStack, buffers, light);
        }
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

    private static void drawLineSegment(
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
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) {
            float half = thickness * 0.5f;
            drawFlatRect(buffers, mat, x0 - half, y0 - half, x0 + half, y0 + half, z, argb);
            return;
        }
        float nx = (-dy / len) * (thickness * 0.5f);
        float ny = (dx / len) * (thickness * 0.5f);
        VertexConsumer vc = buffers.getBuffer(RenderType.textBackground());
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = LightTexture.FULL_BRIGHT;
        vc.addVertex(mat, x0 - nx, y0 - ny, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1 - nx, y1 - ny, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x1 + nx, y1 + ny, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x0 + nx, y0 + ny, z).setColor(r, g, b, a).setLight(light);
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
