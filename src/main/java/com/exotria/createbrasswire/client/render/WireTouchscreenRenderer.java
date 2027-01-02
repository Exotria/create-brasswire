package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoPage;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoWidget;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.ButtonAction;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.CanvasDocument;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PanelStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Locale;

/**
 * Low-overhead {@link BlockEntityRenderer} for {@link WireTouchscreenBlockEntity}.
 *
 * <p>Shares {@link WireScreenRenderer#tryConsumeFrameBudget()} and
 * {@link WireScreenRenderer#alignToScreenFace}, performs Sable-aware distance & back-face culling,
 * offsets to the panel's {@code PlacementDepth}, and draws all 9 Bento widget kinds inside a
 * {@code 120 × 120} virtual canvas.
 */
public final class WireTouchscreenRenderer implements BlockEntityRenderer<WireTouchscreenBlockEntity> {

    private static final float CELL_PX = 120.0f / BentoCanvasLayout.GRID_SIZE; // 10.0f

    private final Font font;

    public WireTouchscreenRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    @Override
    public int getViewDistance() {
        return BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? (int) Math.ceil(BrasswireConfig.CLIENT.screenRenderDistance.get())
                : 32;
    }

    @Override
    public void render(
            WireTouchscreenBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        if (be == null || be.isRemoved()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 worldCenter = SableHelper.projectToGlobal(be.getLevel(), Vec3.atCenterOf(be.getBlockPos()));
        double maxDist = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.screenRenderDistance.get()
                : 32.0;
        if (camPos.distanceToSqr(worldCenter) > maxDist * maxDist) {
            return;
        }

        BlockState state = be.getBlockState();
        if (be.getLevel() != null && !SableHelper.isInSubLevel(be.getLevel(), be.getBlockPos())) {
            Vec3 normal = WireScreenRenderer.faceNormal(state);
            Vec3 toCam = camPos.subtract(worldCenter);
            if (toCam.x * normal.x + toCam.y * normal.y + toCam.z * normal.z < -0.15) {
                return;
            }
        }

        if (!WireScreenRenderer.tryConsumeFrameBudget()) {
            return;
        }
        renderFace(font, state, be, poseStack, bufferSource);
    }

    private static void renderFace(
            Font font,
            BlockState state,
            WireTouchscreenBlockEntity be,
            PoseStack poseStack,
            MultiBufferSource buffers
    ) {
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return;
        }
        CanvasDocument doc = be.getDocument();
        BentoPage page = doc.page(be.getActivePage());
        int themeRgb = be.getAccentRgb() & 0xFFFFFF;
        boolean glass = doc.style() == PanelStyle.HUD_GLASS;

        poseStack.pushPose();
        WireScreenRenderer.alignToScreenFace(
                poseStack,
                state.getValue(AbstractWireBlock.FACE),
                state.getValue(AbstractWireBlock.FACING),
                doc.depth().frontSurfaceZ()
        );
        float scale = (14.0f / 16.0f) / 120.0f;
        poseStack.scale(scale, -scale, scale);
        poseStack.translate(-60.0f, -60.0f, 0.0f);

        Matrix4f mat = poseStack.last().pose();
        if (glass) {
            int alpha = Math.round((doc.glassOpacityPct() / 100.0f) * 255.0f);
            if (alpha > 0) {
                drawRect(buffers, mat, 0, 0, 120, 120, 0.005f, (alpha << 24) | (doc.glassTintRgb() & 0xFFFFFF));
            }
        } else {
            drawRect(buffers, mat, 0, 0, 120, 120, 0.005f, 0xFF0A0F18);
        }

        for (BentoWidget w : page.widgets()) {
            drawWidget(font, be, w, themeRgb, glass, poseStack, buffers, mat);
        }

        poseStack.popPose();
    }

    private static void drawWidget(
            Font font,
            WireTouchscreenBlockEntity be,
            BentoWidget w,
            int themeRgb,
            boolean glass,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat
    ) {
        float x0 = w.x() * CELL_PX + 1.0f;
        float y0 = w.y() * CELL_PX + 1.0f;
        float x1 = (w.x() + w.w()) * CELL_PX - 1.0f;
        float y1 = (w.y() + w.h()) * CELL_PX - 1.0f;
        float cx = (x0 + x1) * 0.5f;
        float cy = (y0 + y1) * 0.5f;
        float ww = Math.max(4.0f, x1 - x0);
        float wh = Math.max(4.0f, y1 - y0);

        int rgb = w.accentRgb() != 0 ? w.accentRgb() : themeRgb;
        int argb = 0xFF000000 | rgb;
        int bgAlpha = glass ? 0x66 : 0xEE;
        int bg = (bgAlpha << 24) | 0x111827;
        int border = (glass ? 0xBB000000 : 0xFF000000) | dimRgb(rgb, 175);

        drawRect(buffers, mat, x0, y0, x1, y1, 0.015f, bg);
        drawOutline(buffers, mat, x0, y0, x1, y1, 0.8f, 0.02f, border);

        switch (w.kind()) {
            case BUTTON -> {
                boolean active = w.action() != ButtonAction.GO_TO_PAGE
                        && be.getOutputChannel(w.channel()) >= (w.minValue() + w.maxValue()) * 0.5;
                if (active) {
                    drawRect(buffers, mat, x0 + 1.2f, y0 + 1.2f, x1 - 1.2f, y1 - 1.2f, 0.022f, (0xAA << 24) | rgb);
                }
                String txt = w.label().isEmpty() ? ("B" + w.channel()) : w.label();
                drawCentered(font, txt, cx, cy - 3.5f, ww - 4.0f, 0.85f, active ? 0xFF090D16 : 0xFFF8FAFC, poseStack, buffers);
            }
            case FOCUS_BUTTON -> {
                drawRect(buffers, mat, x0 + 1, y0 + 1, x1 - 1, y1 - 1, 0.022f, (0x77 << 24) | 0x38BDF8);
                drawCentered(font, "[+]", cx, cy - 3.5f, ww - 2.0f, 0.9f, 0xFFE0F2FE, poseStack, buffers);
            }
            case SLIDER -> {
                double norm = w.valueToNorm(be.getOutputChannel(w.channel()));
                boolean horiz = w.w() >= w.h();
                if (horiz) {
                    float trackY0 = cy - 2.5f;
                    float trackY1 = cy + 2.5f;
                    drawRect(buffers, mat, x0 + 4, trackY0, x1 - 4, trackY1, 0.02f, 0xCC1E293B);
                    float knobX = (float) (x0 + 4 + (ww - 8) * norm);
                    drawRect(buffers, mat, x0 + 4, trackY0, knobX, trackY1, 0.024f, argb);
                    drawRect(buffers, mat, knobX - 1.5f, trackY0 - 2.5f, knobX + 1.5f, trackY1 + 2.5f, 0.028f, 0xFFF8FAFC);
                } else {
                    float trackX0 = cx - 2.5f;
                    float trackX1 = cx + 2.5f;
                    drawRect(buffers, mat, trackX0, y0 + 4, trackX1, y1 - 4, 0.02f, 0xCC1E293B);
                    float knobY = (float) (y1 - 4 - (wh - 8) * norm);
                    drawRect(buffers, mat, trackX0, knobY, trackX1, y1 - 4, 0.024f, argb);
                    drawRect(buffers, mat, trackX0 - 2.5f, knobY - 1.5f, trackX1 + 2.5f, knobY + 1.5f, 0.028f, 0xFFF8FAFC);
                }
                if (!w.label().isEmpty() && wh >= 16.0f) {
                    drawCentered(font, w.label(), cx, y0 + 2.0f, ww - 4.0f, 0.65f, 0xFFCBD5E1, poseStack, buffers);
                }
            }
            case XY_PAD -> {
                drawRect(buffers, mat, x0 + 3, cy - 0.35f, x1 - 3, cy + 0.35f, 0.02f, 0x66475569);
                drawRect(buffers, mat, cx - 0.35f, y0 + 3, cx + 0.35f, y1 - 3, 0.02f, 0x66475569);
                float px = (float) (x0 + 3 + (ww - 6) * BentoCanvasLayout.clamp01(be.getTouchX()));
                float py = (float) (y0 + 3 + (wh - 6) * BentoCanvasLayout.clamp01(1.0 - be.getTouchY()));
                drawRect(buffers, mat, px - 2.0f, py - 2.0f, px + 2.0f, py + 2.0f, 0.03f, argb);
                if (!w.label().isEmpty()) {
                    drawLeft(font, w.label(), x0 + 3, y0 + 2, ww - 6, 0.65f, 0xFF94A3B8, poseStack, buffers);
                }
            }
            case READOUT -> {
                String lbl = w.label().isEmpty() ? ("IN " + w.channel()) : w.label();
                String val = be.getCompactInputText(w.channel());
                if (val.isEmpty()) {
                    val = String.format(Locale.ROOT, "%.1f", be.getInputNumber(w.channel()));
                }
                if (wh >= 18.0f) {
                    drawLeft(font, lbl, x0 + 3, y0 + 2, ww - 6, 0.62f, 0xFF94A3B8, poseStack, buffers);
                    drawCentered(font, val, cx, cy - 1.5f, ww - 6, 1.05f, argb, poseStack, buffers);
                } else {
                    drawCentered(font, lbl + ": " + val, cx, cy - 3.0f, ww - 4, 0.72f, argb, poseStack, buffers);
                }
            }
            case BARGRAPH -> {
                double norm = w.valueToNorm(be.getInputNumber(w.channel()));
                drawRect(buffers, mat, x0 + 3, y0 + 3, x1 - 3, y1 - 3, 0.02f, 0xCC1E293B);
                if (w.w() >= w.h()) {
                    float fx = (float) (x0 + 3 + (ww - 6) * norm);
                    drawRect(buffers, mat, x0 + 3, y0 + 3, fx, y1 - 3, 0.025f, argb);
                } else {
                    float fy = (float) (y1 - 3 - (wh - 6) * norm);
                    drawRect(buffers, mat, x0 + 3, fy, x1 - 3, y1 - 3, 0.025f, argb);
                }
                if (!w.label().isEmpty()) {
                    drawCentered(font, w.label(), cx, cy - 3.0f, ww - 6, 0.68f, 0xFFF8FAFC, poseStack, buffers);
                }
            }
            case LAMP -> {
                boolean lit = be.getInputNumber(w.channel()) > 0.5;
                int lampColor = lit ? argb : (0xCC000000 | dimRgb(rgb, 55));
                drawRect(buffers, mat, x0 + 2.5f, y0 + 2.5f, x1 - 2.5f, y1 - 2.5f, 0.024f, lampColor);
                if (!w.label().isEmpty()) {
                    drawCentered(font, w.label(), cx, cy - 3.0f, ww - 6, 0.65f, lit ? 0xFF090D16 : 0xFFCBD5E1, poseStack, buffers);
                }
            }
            case TERMINAL -> drawWrappedScrollText(
                    font, be, w, be.getScreenFeed(),
                    w.label().isEmpty() ? "TERMINAL" : w.label(),
                    "TERMINAL EMPTY",
                    x0, y0, x1, y1, ww, wh, argb, poseStack, buffers, mat
            );
            case TEXT_BOX -> drawWrappedScrollText(
                    font, be, w, be.resolveTextBoxContent(w),
                    w.label(),
                    "TEXT IN " + w.channel(),
                    x0, y0, x1, y1, ww, wh, argb, poseStack, buffers, mat
            );
            case CAMERA_LINK -> {
                String line1 = be.isCameraLinked() ? "CAM LINKED" : "NO CAM";
                drawCentered(font, line1, cx, cy - 6.0f, ww - 4, 0.72f, be.isCameraLinked() ? 0xFF38BDF8 : 0xFF64748B, poseStack, buffers);
                drawCentered(font, "FOCUS", cx, cy + 2.0f, ww - 4, 0.62f, 0xFF94A3B8, poseStack, buffers);
            }
        }
    }

    private static void drawWrappedScrollText(
            Font font,
            WireTouchscreenBlockEntity be,
            BentoWidget w,
            String rawContent,
            String header,
            String emptyPlaceholder,
            float x0, float y0, float x1, float y1, float ww, float wh,
            int argb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat
    ) {
        boolean hasHeader = header != null && !header.isEmpty() && wh >= 20.0f;
        float textTop = y0 + (hasHeader ? 10.5f : 2.5f);
        if (hasHeader) {
            drawLeft(font, header, x0 + 3, y0 + 2, ww - 6, 0.58f, 0xFF94A3B8, poseStack, buffers);
            drawRect(buffers, mat, x0 + 2, y0 + 8.5f, x1 - 2, y0 + 9.2f, 0.021f, 0x88475569);
        }

        int cols = BentoCanvasLayout.estimateCharsPerLine(w.w(), 0.58);
        List<String> wrapped = BentoCanvasLayout.wrapText(rawContent, cols);
        if (wrapped.isEmpty()) {
            drawCentered(font, emptyPlaceholder, (x0 + x1) * 0.5f, textTop + Math.max(0.0f, (y1 - textTop) * 0.5f - 3.0f),
                    ww - 6, 0.55f, 0xFF64748B, poseStack, buffers);
            return;
        }

        int visible = BentoCanvasLayout.estimateVisibleLines(w.h(), hasHeader, 6.8);
        int scroll = BentoCanvasLayout.clampScrollOffset(be.getWidgetScrollOffset(be.getActivePage(), w.id()), wrapped.size(), visible);
        boolean overflow = wrapped.size() > visible;
        float lineMaxW = ww - (overflow ? 10.0f : 6.0f);

        int end = Math.min(wrapped.size(), scroll + visible);
        for (int i = scroll; i < end; i++) {
            float ly = textTop + (i - scroll) * 6.8f;
            if (ly + 5.0f > y1) {
                break;
            }
            drawLeft(font, wrapped.get(i), x0 + 3, ly, lineMaxW, 0.58f, argb, poseStack, buffers);
        }

        if (overflow) {
            float trackTop = textTop;
            float trackBot = y1 - 2.0f;
            float trackH = Math.max(4.0f, trackBot - trackTop);
            drawRect(buffers, mat, x1 - 3.5f, trackTop, x1 - 1.5f, trackBot, 0.022f, 0x881E293B);
            float thumbH = Math.max(4.0f, trackH * ((float) visible / wrapped.size()));
            float maxScroll = Math.max(1.0f, wrapped.size() - visible);
            float thumbTop = trackTop + (trackH - thumbH) * (scroll / maxScroll);
            drawRect(buffers, mat, x1 - 3.5f, thumbTop, x1 - 1.5f, thumbTop + thumbH, 0.026f, argb);
        }
    }

    private static void drawCentered(
            Font font, String text, float cx, float y, float maxW, float maxScale, int argb,
            PoseStack poseStack, MultiBufferSource buffers
    ) {
        if (text == null || text.isEmpty()) return;
        int w = Math.max(1, font.width(text));
        float scale = Math.min(maxScale, Math.max(0.25f, maxW / w));
        poseStack.pushPose();
        poseStack.translate(cx, y, 0.05f);
        poseStack.scale(scale, scale, 1.0f);
        font.drawInBatch(text, -w * 0.5f, 0, argb, false, poseStack.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    private static void drawLeft(
            Font font, String text, float x, float y, float maxW, float maxScale, int argb,
            PoseStack poseStack, MultiBufferSource buffers
    ) {
        if (text == null || text.isEmpty()) return;
        int w = Math.max(1, font.width(text));
        float scale = Math.min(maxScale, Math.max(0.25f, maxW / w));
        poseStack.pushPose();
        poseStack.translate(x, y, 0.05f);
        poseStack.scale(scale, scale, 1.0f);
        font.drawInBatch(text, 0, 0, argb, false, poseStack.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    private static void drawOutline(
            MultiBufferSource buffers, Matrix4f mat,
            float x0, float y0, float x1, float y1, float t, float z, int argb
    ) {
        drawRect(buffers, mat, x0, y0, x1, y0 + t, z, argb);
        drawRect(buffers, mat, x0, y1 - t, x1, y1, z, argb);
        drawRect(buffers, mat, x0, y0, x0 + t, y1, z, argb);
        drawRect(buffers, mat, x1 - t, y0, x1, y1, z, argb);
    }

    private static void drawRect(
            MultiBufferSource buffers, Matrix4f mat,
            float x0, float y0, float x1, float y1, float z, int argb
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

    private static int dimRgb(int rgb, int factor255) {
        int r = (((rgb >> 16) & 0xFF) * factor255) / 255;
        int g = (((rgb >> 8) & 0xFF) * factor255) / 255;
        int b = ((rgb & 0xFF) * factor255) / 255;
        return (r << 16) | (g << 8) | b;
    }
}
