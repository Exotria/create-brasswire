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
import com.exotria.createbrasswire.core.screen.BentoRenderAccess;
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
 * Low-overhead {@link BlockEntityRenderer} for {@link WireTouchscreenBlockEntity} and shared
 * {@link BentoRenderAccess} canvas renderer for upgraded screens and contraption actors.
 *
 * <p>Uses generous virtual Z-layer spacing (~1.5 mm world-space delta per layer, total stack
 * {@code < 0.01} blocks) so stacked {@link RenderType#textBackground()} quads never Z-fight at
 * 15–32 blocks while staying strictly inside the touchscreen's own block boundary.
 */
public final class WireTouchscreenRenderer implements BlockEntityRenderer<WireTouchscreenBlockEntity> {

    private static final float CELL_PX = 120.0f / BentoCanvasLayout.GRID_SIZE; // 10.0f

    // Generous virtual Z layers (multiplied by scale = 0.00729 => ~1.46 mm world gap per layer)
    private static final float Z_BACKDROP = 0.05f;
    private static final float Z_WIDGET_BG = 0.25f;
    private static final float Z_TRACK = 0.45f;
    private static final float Z_BORDER = 0.65f;
    private static final float Z_FILL = 0.85f;
    private static final float Z_KNOB = 1.05f;
    private static final float Z_TEXT = 1.30f;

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
    public net.minecraft.world.phys.AABB getRenderBoundingBox(WireTouchscreenBlockEntity be) {
        if (be != null && !be.isSpanSlave() && (be.getSpanWidth() > 1 || be.getSpanHeight() > 1)) {
            return com.exotria.createbrasswire.content.screen.ScreenSpanManager.computeSpanBoundsAabb(
                    be.getBlockPos(),
                    be.getBlockState(),
                    be.getSpanWidth(),
                    be.getSpanHeight(),
                    be.getSpanTileCol(),
                    be.getSpanTileRow()
            );
        }
        return new net.minecraft.world.phys.AABB(be != null ? be.getBlockPos() : net.minecraft.core.BlockPos.ZERO);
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
        if (be == null || be.isRemoved() || be.isSpanSlave()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        net.minecraft.world.phys.AABB spanBounds = getRenderBoundingBox(be);
        Vec3 localCenter = spanBounds.getCenter();
        Vec3 worldCenter = SableHelper.projectToGlobal(be.getLevel(), localCenter);
        double spanRadius = Math.sqrt(
                spanBounds.getXsize() * spanBounds.getXsize()
                        + spanBounds.getYsize() * spanBounds.getYsize()
                        + spanBounds.getZsize() * spanBounds.getZsize()
        ) * 0.5;
        double maxDist = (BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.screenRenderDistance.get()
                : 32.0) + spanRadius;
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
        renderCanvasFace(font, state, be, poseStack, bufferSource);
    }

    /**
     * Block-entity-agnostic Bento {@code 12 × 12} face renderer shared across stationary
     * {@code WireTouchscreen}, upgraded {@code WireScreen}, and contraption actors.
     */
    public static void renderCanvasFace(
            Font font,
            BlockState state,
            BentoRenderAccess view,
            PoseStack poseStack,
            MultiBufferSource buffers
    ) {
        if (font == null || state == null || view == null) {
            return;
        }
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return;
        }
        CanvasDocument doc = view.getDocument();
        BentoPage page = doc.page(view.getActivePage());
        int themeRgb = view.getAccentRgb() & 0xFFFFFF;
        PanelStyle effectiveStyle = state.hasProperty(com.exotria.createbrasswire.content.screen.WireTouchscreenBlock.STYLE)
                ? state.getValue(com.exotria.createbrasswire.content.screen.WireTouchscreenBlock.STYLE).toModel()
                : doc.style();
        BentoCanvasLayout.PlacementDepth effectiveDepth = state.hasProperty(com.exotria.createbrasswire.content.screen.WireTouchscreenBlock.DEPTH)
                ? state.getValue(com.exotria.createbrasswire.content.screen.WireTouchscreenBlock.DEPTH).toModel()
                : doc.depth();
        boolean glass = effectiveStyle == PanelStyle.HUD_GLASS;

        int spanW = view.getSpanWidth();
        int spanH = view.getSpanHeight();
        int masterCol = view.getSpanTileCol();
        int masterRow = view.getSpanTileRow();
        com.exotria.createbrasswire.core.screen.ScreenSpanLayout.VirtualCanvasRect rect =
                com.exotria.createbrasswire.core.screen.ScreenSpanLayout.computeVirtualCanvasRect(
                        spanW, spanH, masterCol, masterRow, doc.scaleMode()
                );

        poseStack.pushPose();
        WireScreenRenderer.alignToScreenFace(
                poseStack,
                state.getValue(AbstractWireBlock.FACE),
                state.getValue(AbstractWireBlock.FACING),
                effectiveDepth.frontSurfaceZ()
        );
        // Keep constant virtual pixel scale so ~1.5 mm Z-layer spacing stays identical across span sizes
        float scale = (14.0f / 16.0f) / 120.0f;
        poseStack.scale(scale, -scale, scale);
        poseStack.translate(rect.originX(), rect.originY(), 0.0f);

        Matrix4f mat = poseStack.last().pose();
        if (glass) {
            int alpha = Math.round((doc.glassOpacityPct() / 100.0f) * 255.0f);
            if (alpha > 0) {
                drawRect(buffers, mat, 0, 0, rect.fullW(), rect.fullH(), Z_BACKDROP,
                        (alpha << 24) | (doc.glassTintRgb() & 0xFFFFFF));
            }
        } else {
            drawRect(buffers, mat, 0, 0, rect.fullW(), rect.fullH(), Z_BACKDROP, 0xFF0A0F18);
        }

        float cellW = rect.activeW() / BentoCanvasLayout.GRID_SIZE;
        float cellH = rect.activeH() / BentoCanvasLayout.GRID_SIZE;
        float offX = rect.activeX();
        float offY = rect.activeY();

        for (BentoWidget w : page.widgets()) {
            drawWidget(font, view, w, cellW, cellH, offX, offY, spanW, spanH, doc.scaleMode(),
                    themeRgb, glass, poseStack, buffers, mat);
        }

        poseStack.popPose();
    }

    private static void drawWidget(
            Font font,
            BentoRenderAccess view,
            BentoWidget w,
            float cellW,
            float cellH,
            float offX,
            float offY,
            int spanW,
            int spanH,
            com.exotria.createbrasswire.core.screen.ScreenSpanLayout.ScaleMode scaleMode,
            int themeRgb,
            boolean glass,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat
    ) {
        float x0 = offX + w.x() * cellW + 1.0f;
        float y0 = offY + w.y() * cellH + 1.0f;
        float x1 = offX + (w.x() + w.w()) * cellW - 1.0f;
        float y1 = offY + (w.y() + w.h()) * cellH - 1.0f;
        float cx = (x0 + x1) * 0.5f;
        float cy = (y0 + y1) * 0.5f;
        float ww = Math.max(4.0f, x1 - x0);
        float wh = Math.max(4.0f, y1 - y0);

        int rgb = w.accentRgb() != 0 ? w.accentRgb() : themeRgb;
        int argb = 0xFF000000 | rgb;
        int bgAlpha = glass ? 0x66 : 0xEE;
        int bg = (bgAlpha << 24) | 0x111827;
        int border = (glass ? 0xBB000000 : 0xFF000000) | dimRgb(rgb, 175);

        drawRect(buffers, mat, x0, y0, x1, y1, Z_WIDGET_BG, bg);
        drawOutline(buffers, mat, x0, y0, x1, y1, 1.4f, Z_BORDER, border);

        switch (w.kind()) {
            case BUTTON -> {
                boolean active = w.action() != ButtonAction.GO_TO_PAGE
                        && view.getOutputChannel(w.channel()) >= (w.minValue() + w.maxValue()) * 0.5;
                if (active) {
                    drawRect(buffers, mat, x0 + 1.6f, y0 + 1.6f, x1 - 1.6f, y1 - 1.6f, Z_FILL, (0xAA << 24) | rgb);
                }
                String txt = w.label().isEmpty() ? ("B" + w.channel()) : w.label();
                drawCentered(font, txt, cx, cy - 3.5f, ww - 4.0f, 0.85f, active ? 0xFF090D16 : 0xFFF8FAFC, poseStack, buffers);
            }
            case FOCUS_BUTTON -> {
                drawRect(buffers, mat, x0 + 1.6f, y0 + 1.6f, x1 - 1.6f, y1 - 1.6f, Z_FILL, (0x77 << 24) | 0x38BDF8);
                drawCentered(font, "[+]", cx, cy - 3.5f, ww - 2.0f, 0.9f, 0xFFE0F2FE, poseStack, buffers);
            }
            case SLIDER -> {
                double norm = w.valueToNorm(view.getOutputChannel(w.channel()));
                boolean horiz = w.w() >= w.h();
                if (horiz) {
                    float trackY0 = cy - 2.5f;
                    float trackY1 = cy + 2.5f;
                    drawRect(buffers, mat, x0 + 4, trackY0, x1 - 4, trackY1, Z_TRACK, 0xCC1E293B);
                    float knobX = (float) (x0 + 4 + (ww - 8) * norm);
                    drawRect(buffers, mat, x0 + 4, trackY0, knobX, trackY1, Z_FILL, argb);
                    drawRect(buffers, mat, knobX - 1.5f, trackY0 - 2.5f, knobX + 1.5f, trackY1 + 2.5f, Z_KNOB, 0xFFF8FAFC);
                } else {
                    float trackX0 = cx - 2.5f;
                    float trackX1 = cx + 2.5f;
                    drawRect(buffers, mat, trackX0, y0 + 4, trackX1, y1 - 4, Z_TRACK, 0xCC1E293B);
                    float knobY = (float) (y1 - 4 - (wh - 8) * norm);
                    drawRect(buffers, mat, trackX0, knobY, trackX1, y1 - 4, Z_FILL, argb);
                    drawRect(buffers, mat, trackX0 - 2.5f, knobY - 1.5f, trackX1 + 2.5f, knobY + 1.5f, Z_KNOB, 0xFFF8FAFC);
                }
                if (!w.label().isEmpty() && wh >= 16.0f) {
                    drawCentered(font, w.label(), cx, y0 + 2.0f, ww - 4.0f, 0.65f, 0xFFCBD5E1, poseStack, buffers);
                }
            }
            case XY_PAD -> {
                drawRect(buffers, mat, x0 + 3, cy - 0.35f, x1 - 3, cy + 0.35f, Z_TRACK, 0x66475569);
                drawRect(buffers, mat, cx - 0.35f, y0 + 3, cx + 0.35f, y1 - 3, Z_TRACK, 0x66475569);
                float px = (float) (x0 + 3 + (ww - 6) * BentoCanvasLayout.clamp01(view.getTouchX()));
                float py = (float) (y0 + 3 + (wh - 6) * BentoCanvasLayout.clamp01(1.0 - view.getTouchY()));
                drawRect(buffers, mat, px - 2.0f, py - 2.0f, px + 2.0f, py + 2.0f, Z_KNOB, argb);
                if (!w.label().isEmpty()) {
                    drawLeft(font, w.label(), x0 + 3, y0 + 2, ww - 6, 0.65f, 0xFF94A3B8, poseStack, buffers);
                }
            }
            case READOUT -> {
                String lbl = w.label().isEmpty() ? ("IN " + w.channel()) : w.label();
                String val = view.getCompactInputText(w.channel());
                if (val.isEmpty()) {
                    val = String.format(Locale.ROOT, "%.1f", view.getInputNumber(w.channel()));
                }
                if (wh >= 18.0f) {
                    drawLeft(font, lbl, x0 + 3, y0 + 2, ww - 6, 0.62f, 0xFF94A3B8, poseStack, buffers);
                    drawCentered(font, val, cx, cy - 1.5f, ww - 6, 1.05f, argb, poseStack, buffers);
                } else {
                    drawCentered(font, lbl + ": " + val, cx, cy - 3.0f, ww - 4, 0.72f, argb, poseStack, buffers);
                }
            }
            case BARGRAPH -> {
                double norm = w.valueToNorm(view.getInputNumber(w.channel()));
                drawRect(buffers, mat, x0 + 3, y0 + 3, x1 - 3, y1 - 3, Z_TRACK, 0xCC1E293B);
                if (w.w() >= w.h()) {
                    float fx = (float) (x0 + 3 + (ww - 6) * norm);
                    drawRect(buffers, mat, x0 + 3, y0 + 3, fx, y1 - 3, Z_FILL, argb);
                } else {
                    float fy = (float) (y1 - 3 - (wh - 6) * norm);
                    drawRect(buffers, mat, x0 + 3, fy, x1 - 3, y1 - 3, Z_FILL, argb);
                }
                if (!w.label().isEmpty()) {
                    drawCentered(font, w.label(), cx, cy - 3.0f, ww - 6, 0.68f, 0xFFF8FAFC, poseStack, buffers);
                }
            }
            case LAMP -> {
                boolean lit = view.getInputNumber(w.channel()) > 0.5;
                int lampColor = lit ? argb : (0xCC000000 | dimRgb(rgb, 55));
                drawRect(buffers, mat, x0 + 2.5f, y0 + 2.5f, x1 - 2.5f, y1 - 2.5f, Z_FILL, lampColor);
                if (!w.label().isEmpty()) {
                    drawCentered(font, w.label(), cx, cy - 3.0f, ww - 6, 0.65f, lit ? 0xFF090D16 : 0xFFCBD5E1, poseStack, buffers);
                }
            }
            case TERMINAL -> drawWrappedScrollText(
                    font, view, w, view.getScreenFeed(),
                    w.label().isEmpty() ? "TERMINAL" : w.label(),
                    "TERMINAL EMPTY",
                    x0, y0, x1, y1, ww, wh, spanW, spanH, scaleMode, argb, poseStack, buffers, mat
            );
            case TEXT_BOX -> drawWrappedScrollText(
                    font, view, w, view.resolveTextBoxContent(w),
                    w.label(),
                    "TEXT IN " + w.channel(),
                    x0, y0, x1, y1, ww, wh, spanW, spanH, scaleMode, argb, poseStack, buffers, mat
            );
            case CAMERA_LINK -> {
                String line1 = view.isCameraLinked() ? "CAM LINKED" : "NO CAM";
                drawCentered(font, line1, cx, cy - 6.0f, ww - 4, 0.72f, view.isCameraLinked() ? 0xFF38BDF8 : 0xFF64748B, poseStack, buffers);
                drawCentered(font, "FOCUS", cx, cy + 2.0f, ww - 4, 0.62f, 0xFF94A3B8, poseStack, buffers);
            }
            case LEDGER -> drawLedger(font, view, x0, y0, ww, wh, rgb, argb, poseStack, buffers, mat);
        }
    }

    private static void drawLedger(
            Font font,
            BentoRenderAccess view,
            float x0,
            float y0,
            float ww,
            float wh,
            int rgb,
            int argb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat
    ) {
        var ledger = view.getDocument().ledger();
        var snap = view.getLedgerSnapshot();
        var vp = com.exotria.createbrasswire.core.screen.WireScreenLedger.computeViewport(
                ww, wh, ledger.cols(), ledger.rows(), ledger.showHeaders(),
                view.getLedgerScrollCol(), view.getLedgerScrollRow()
        );

        float gridX0 = x0 + vp.headerColW();
        float gridY0 = y0 + vp.headerRowH();
        float gridW = vp.visibleCols() * vp.cellW();
        float gridH = vp.visibleRows() * vp.cellH();
        int selCol = snap.selectedCol1Based() - 1;
        int selRow = snap.selectedRow1Based() - 1;

        if (vp.showHeaders()) {
            drawRect(buffers, mat, x0, y0, x0 + vp.headerColW() + gridW, gridY0, Z_TRACK, 0xDD1E293B);
            drawRect(buffers, mat, x0, gridY0, gridX0, gridY0 + gridH, Z_TRACK, 0xDD1E293B);
            drawCentered(font, "#", x0 + vp.headerColW() * 0.5f, y0 + 2.0f, vp.headerColW() - 2.0f, 0.55f, 0xFF64748B, poseStack, buffers);
            for (int vc = 0; vc < vp.visibleCols(); vc++) {
                int col = vp.scrollCol() + vc;
                float cx0 = gridX0 + vc * vp.cellW();
                int colColor = (col == selCol) ? argb : 0xFFCBD5E1;
                drawCentered(font, com.exotria.createbrasswire.core.screen.WireScreenLedger.CellRef.colName(col),
                        cx0 + vp.cellW() * 0.5f, y0 + 2.0f, vp.cellW() - 2.0f, 0.58f, colColor, poseStack, buffers);
            }
            for (int vr = 0; vr < vp.visibleRows(); vr++) {
                int row = vp.scrollRow() + vr;
                float cy0 = gridY0 + vr * vp.cellH();
                int rowColor = (row == selRow) ? argb : 0xFF94A3B8;
                float rowScale = Math.min(0.55f, Math.max(0.32f, (vp.cellH() - 2.0f) / 9.0f));
                drawCentered(font, Integer.toString(row + 1),
                        x0 + vp.headerColW() * 0.5f, cy0 + (vp.cellH() - 7.0f * rowScale) * 0.5f,
                        vp.headerColW() - 2.0f, rowScale, rowColor, poseStack, buffers);
            }
        }

        // Gridlines & cell backgrounds/content
        for (int vr = 0; vr < vp.visibleRows(); vr++) {
            int row = vp.scrollRow() + vr;
            float cy0 = gridY0 + vr * vp.cellH();
            float cy1 = cy0 + vp.cellH();
            for (int vc = 0; vc < vp.visibleCols(); vc++) {
                int col = vp.scrollCol() + vc;
                float cx0 = gridX0 + vc * vp.cellW();
                float cx1 = cx0 + vp.cellW();
                var cell = snap.cell(col, row);
                boolean selected = (col == selCol && row == selRow);

                int cellBg;
                if (cell.error() != com.exotria.createbrasswire.core.screen.WireScreenLedger.CellError.NONE) {
                    cellBg = 0x77450A0A;
                } else if (selected) {
                    cellBg = (0x44 << 24) | rgb;
                } else {
                    cellBg = (row % 2 == 0) ? 0x440F172A : 0x221E293B;
                }
                drawRect(buffers, mat, cx0 + 0.3f, cy0 + 0.3f, cx1 - 0.3f, cy1 - 0.3f, Z_TRACK, cellBg);
                drawOutline(buffers, mat, cx0, cy0, cx1, cy1, 0.35f, Z_BORDER, 0x66334155);

                if (selected) {
                    drawOutline(buffers, mat, cx0 + 0.3f, cy0 + 0.3f, cx1 - 0.3f, cy1 - 0.3f, 0.85f, Z_KNOB, 0xFFFDE68A);
                }

                if (cell.checkbox()) {
                    float boxSz = Math.max(3.5f, Math.min(7.0f, Math.min(vp.cellW(), vp.cellH()) - 3.0f));
                    float bx0 = (cx0 + cx1 - boxSz) * 0.5f;
                    float by0 = (cy0 + cy1 - boxSz) * 0.5f;
                    drawOutline(buffers, mat, bx0, by0, bx0 + boxSz, by0 + boxSz, 0.65f, Z_FILL, argb);
                    if (cell.checked()) {
                        drawRect(buffers, mat, bx0 + 0.7f, by0 + 0.7f, bx0 + boxSz - 0.7f, by0 + boxSz - 0.7f, Z_FILL, argb);
                        float xScale = Math.min(0.60f, Math.max(0.30f, (boxSz - 1.0f) / 8.0f));
                        drawCentered(font, "X", (cx0 + cx1) * 0.5f, by0 + (boxSz - 7.0f * xScale) * 0.5f,
                                boxSz, xScale, 0xFF090D16, poseStack, buffers);
                    }
                } else if (!cell.displayText().isEmpty()) {
                    int txtColor = cell.error() != com.exotria.createbrasswire.core.screen.WireScreenLedger.CellError.NONE
                            ? 0xFFF87171
                            : (cell.formula() ? argb : 0xFFF1F5F9);
                    float maxScale = Math.min(0.62f, Math.max(0.30f, (vp.cellH() - 2.5f) / 9.0f));
                    drawCentered(font, cell.displayText(), (cx0 + cx1) * 0.5f,
                            cy0 + (vp.cellH() - 7.5f * maxScale) * 0.5f,
                            Math.max(4.0f, vp.cellW() - 2.5f), maxScale, txtColor, poseStack, buffers);
                }

                if (cell.boundOutChannel() > 0) {
                    drawRect(buffers, mat, cx1 - 2.6f, cy0 + 0.8f, cx1 - 0.8f, cy0 + 2.6f, Z_KNOB, 0xFFF59E0B);
                }
            }
        }

        // Vertical scrollbar on right strip
        if (vp.needsVScroll()) {
            float sx0 = gridX0 + gridW + 0.5f;
            float sx1 = sx0 + vp.vScrollW() - 1.0f;
            float sy0 = gridY0;
            float sy1 = gridY0 + gridH;
            drawRect(buffers, mat, sx0, sy0, sx1, sy1, Z_TRACK, 0xAA1E293B);
            float trackTop = sy0 + 6.0f;
            float trackBot = Math.max(trackTop + 4.0f, sy1 - 6.0f);
            float trackH = trackBot - trackTop;
            float thumbH = Math.max(4.0f, trackH * ((float) vp.visibleRows() / vp.totalRows()));
            float maxSr = Math.max(1.0f, vp.totalRows() - vp.visibleRows());
            float thumbTop = trackTop + (trackH - thumbH) * (vp.scrollRow() / maxSr);
            drawRect(buffers, mat, sx0 + 0.8f, thumbTop, sx1 - 0.8f, thumbTop + thumbH, Z_FILL, argb);
            drawCentered(font, "^", (sx0 + sx1) * 0.5f, sy0 + 0.8f, vp.vScrollW(), 0.48f, 0xFFCBD5E1, poseStack, buffers);
            drawCentered(font, "v", (sx0 + sx1) * 0.5f, sy1 - 5.2f, vp.vScrollW(), 0.48f, 0xFFCBD5E1, poseStack, buffers);
        }

        // Horizontal scrollbar on bottom strip
        if (vp.needsHScroll()) {
            float sx0 = gridX0;
            float sx1 = gridX0 + gridW;
            float sy0 = gridY0 + gridH + 0.5f;
            float sy1 = sy0 + vp.hScrollH() - 1.0f;
            drawRect(buffers, mat, sx0, sy0, sx1, sy1, Z_TRACK, 0xAA1E293B);
            float trackLeft = sx0 + 6.0f;
            float trackRight = Math.max(trackLeft + 4.0f, sx1 - 6.0f);
            float trackW = trackRight - trackLeft;
            float thumbW = Math.max(4.0f, trackW * ((float) vp.visibleCols() / vp.totalCols()));
            float maxSc = Math.max(1.0f, vp.totalCols() - vp.visibleCols());
            float thumbLeft = trackLeft + (trackW - thumbW) * (vp.scrollCol() / maxSc);
            drawRect(buffers, mat, thumbLeft, sy0 + 0.8f, thumbLeft + thumbW, sy1 - 0.8f, Z_FILL, argb);
            drawCentered(font, "<", sx0 + 3.0f, sy0 + 0.8f, 5.5f, 0.48f, 0xFFCBD5E1, poseStack, buffers);
            drawCentered(font, ">", sx1 - 3.0f, sy0 + 0.8f, 5.5f, 0.48f, 0xFFCBD5E1, poseStack, buffers);
        }
    }

    private static void drawWrappedScrollText(
            Font font,
            BentoRenderAccess view,
            BentoWidget w,
            String rawContent,
            String header,
            String emptyPlaceholder,
            float x0, float y0, float x1, float y1, float ww, float wh,
            int spanW, int spanH,
            com.exotria.createbrasswire.core.screen.ScreenSpanLayout.ScaleMode scaleMode,
            int argb,
            PoseStack poseStack,
            MultiBufferSource buffers,
            Matrix4f mat
    ) {
        boolean hasHeader = header != null && !header.isEmpty() && wh >= 20.0f;
        float textTop = y0 + (hasHeader ? 10.5f : 2.5f);
        if (hasHeader) {
            drawLeft(font, header, x0 + 3, y0 + 2, ww - 6, 0.58f, 0xFF94A3B8, poseStack, buffers);
            drawRect(buffers, mat, x0 + 2, y0 + 8.5f, x1 - 2, y0 + 9.2f, Z_TRACK, 0x88475569);
        }

        int cols = BentoCanvasLayout.estimateCharsPerLine(w.w(), 0.58, spanW, spanH, scaleMode);
        List<String> wrapped = BentoCanvasLayout.wrapText(rawContent, cols);
        if (wrapped.isEmpty()) {
            drawCentered(font, emptyPlaceholder, (x0 + x1) * 0.5f, textTop + Math.max(0.0f, (y1 - textTop) * 0.5f - 3.0f),
                    ww - 6, 0.55f, 0xFF64748B, poseStack, buffers);
            return;
        }

        int visible = BentoCanvasLayout.estimateVisibleLines(w.h(), hasHeader, 6.8, spanW, spanH, scaleMode);
        int scroll = BentoCanvasLayout.clampScrollOffset(view.getWidgetScrollOffset(view.getActivePage(), w.id()), wrapped.size(), visible);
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
            drawRect(buffers, mat, x1 - 3.5f, trackTop, x1 - 1.5f, trackBot, Z_TRACK, 0x881E293B);
            float thumbH = Math.max(4.0f, trackH * ((float) visible / wrapped.size()));
            float maxScroll = Math.max(1.0f, wrapped.size() - visible);
            float thumbTop = trackTop + (trackH - thumbH) * (scroll / maxScroll);
            drawRect(buffers, mat, x1 - 3.5f, thumbTop, x1 - 1.5f, thumbTop + thumbH, Z_FILL, argb);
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
        poseStack.translate(cx, y, Z_TEXT);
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
        poseStack.translate(x, y, Z_TEXT);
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
