package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoPage;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoWidget;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.ButtonAction;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.CanvasDocument;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.HitResult;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.WidgetKind;
import com.exotria.createbrasswire.core.screen.WireScreenLedger;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import com.exotria.createbrasswire.network.TouchscreenInteractPayload;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Player-local interactive cursor overlay ({@code 228 × 224 px}, GUI Scale 3 safe) opened when
 * clicking a {@link WidgetKind#FOCUS_BUTTON} or {@link WidgetKind#CAMERA_LINK} widget.
 *
 * <p>Only the clicking player enters focus mode; other players are unaffected and no wire fires
 * when opening or closing this screen. Supports smooth cursor dragging on {@code SLIDER} and
 * {@code XY_PAD} widgets, player-local text scrolling via mouse wheel or tap, and inline cell
 * formula/checkbox/output-binding editing when a {@link WidgetKind#LEDGER} widget is on-screen.
 */
public class WireTouchscreenFocusScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 228;
    private static final int PANEL_H = 224;
    private static final int MAX_CANVAS_W = 204;
    private static final int MAX_CANVAS_H = 186;
    private static final int LEDGER_MAX_CANVAS_H = 168;
    private static final long DRAG_PACKET_INTERVAL_MS = 50L; // <= 20 Hz while dragging

    private final WireTouchscreenBlockEntity be;
    private final Map<Integer, Integer> localScrollOffsets = new HashMap<>();
    private int left;
    private int top;
    private int canvasX;
    private int canvasY;
    private int canvasW = 192;
    private int canvasH = 192;
    private int localPage;

    // Smooth cursor drag state for SLIDER / XY_PAD
    private int activeDragWidgetId = -1;
    private long lastDragSendMs = 0L;
    private int previewSliderWidgetId = -1;
    private double previewSliderValue = 0.0;
    private boolean hasPreviewXY = false;
    private double previewTouchX = 0.5;
    private double previewTouchY = 0.5;

    // Inline Ledger cell/formula editor state
    private EditBox formulaBox;
    private Button applyCellBtn;
    private Button toggleCheckBtn;
    private Button bindOutBtn;
    private int localEditCol = -1;
    private int localEditRow = -1;
    private int lastBeSelCol = -2;
    private int lastBeSelRow = -2;

    public WireTouchscreenFocusScreen(WireTouchscreenBlockEntity be) {
        super(Component.translatable("screen.create_brasswire.touchscreen.focus_title"));
        this.be = be;
        this.localPage = be.getActivePage();
    }

    private boolean activePageHasLedger() {
        for (BentoWidget w : be.getDocument().page(localPage).widgets()) {
            if (w.kind() == WidgetKind.LEDGER) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void init() {
        clearWidgets();
        left = (width - PANEL_W) / 2;
        top = Math.max(4, (height - PANEL_H) / 2);
        boolean hasLedger = activePageHasLedger();
        int effMaxCanvasH = hasLedger ? LEDGER_MAX_CANVAS_H : MAX_CANVAS_H;
        int[] dims = com.exotria.createbrasswire.core.screen.ScreenSpanLayout.computeFocusCanvasSize(
                MAX_CANVAS_W, effMaxCanvasH,
                be.getSpanWidth(), be.getSpanHeight(),
                be.getDocument().scaleMode()
        );
        canvasW = dims[0];
        canvasH = dims[1];
        canvasX = left + (PANEL_W - canvasW) / 2;
        canvasY = top + 20 + (effMaxCanvasH - canvasH) / 2;

        addRenderableWidget(Button.builder(
                Component.literal("×"),
                btn -> onClose()
        ).bounds(left + PANEL_W - 20, top + 3, 16, 14).build());

        formulaBox = null;
        applyCellBtn = null;
        toggleCheckBtn = null;
        bindOutBtn = null;

        if (hasLedger) {
            if (localEditCol < 0 && be.getLedgerSelectedCol() >= 0) {
                localEditCol = be.getLedgerSelectedCol();
                localEditRow = be.getLedgerSelectedRow();
            }
            lastBeSelCol = be.getLedgerSelectedCol();
            lastBeSelRow = be.getLedgerSelectedRow();

            int barY = top + PANEL_H - 31;
            int fx = left + 7;

            formulaBox = new EditBox(font, fx + 26, barY, 116, 15,
                    Component.translatable("screen.create_brasswire.touchscreen.ledger_formula_box"));
            formulaBox.setMaxLength(WireScreenLedger.MAX_CELL_LEN);
            addRenderableWidget(formulaBox);

            applyCellBtn = Button.builder(Component.literal("✓"), btn -> commitLedgerCellEdit())
                    .bounds(fx + 144, barY, 18, 15)
                    .tooltip(Tooltip.create(Component.translatable("screen.create_brasswire.touchscreen.ledger_apply_tip")))
                    .build();
            addRenderableWidget(applyCellBtn);

            toggleCheckBtn = Button.builder(Component.literal("[x]"), btn -> toggleSelectedCellCheckbox())
                    .bounds(fx + 164, barY, 18, 15)
                    .tooltip(Tooltip.create(Component.translatable("screen.create_brasswire.touchscreen.ledger_check_tip")))
                    .build();
            addRenderableWidget(toggleCheckBtn);

            bindOutBtn = Button.builder(Component.literal("O:-"), btn -> cycleSelectedCellOutputBinding())
                    .bounds(fx + 184, barY, 30, 15)
                    .tooltip(Tooltip.create(Component.translatable("screen.create_brasswire.touchscreen.ledger_out_tip")))
                    .build();
            addRenderableWidget(bindOutBtn);

            refreshLedgerEditorControls(true);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (be.isRemoved()) {
            onClose();
            return;
        }
        if (activePageHasLedger()) {
            int beCol = be.getLedgerSelectedCol();
            int beRow = be.getLedgerSelectedRow();
            if (beCol != lastBeSelCol || beRow != lastBeSelRow) {
                lastBeSelCol = beCol;
                lastBeSelRow = beRow;
                if (beCol >= 0 && beRow >= 0 && (beCol != localEditCol || beRow != localEditRow)) {
                    localEditCol = beCol;
                    localEditRow = beRow;
                    refreshLedgerEditorControls(true);
                    return;
                }
            }
            refreshLedgerEditorControls(false);
        }
    }

    private boolean hasValidSelectedLedgerCell() {
        var ledger = be.getDocument().ledger();
        return localEditCol >= 0 && localEditCol < ledger.cols()
                && localEditRow >= 0 && localEditRow < ledger.rows();
    }

    private void refreshLedgerEditorControls(boolean resetFormulaText) {
        if (formulaBox == null) {
            return;
        }
        boolean valid = hasValidSelectedLedgerCell();
        formulaBox.active = valid;
        formulaBox.setEditable(valid);
        if (applyCellBtn != null) applyCellBtn.active = valid;
        if (toggleCheckBtn != null) toggleCheckBtn.active = valid;
        if (bindOutBtn != null) {
            bindOutBtn.active = valid;
            int outCh = valid ? be.getDocument().ledger().boundOutputChannel(localEditCol, localEditRow) : 0;
            bindOutBtn.setMessage(Component.literal(outCh > 0 ? ("O:" + outCh) : "O:-"));
        }
        if (resetFormulaText) {
            if (valid) {
                formulaBox.setValue(be.getDocument().ledger().cellSpec(localEditCol, localEditRow).editorText());
                formulaBox.moveCursorToEnd(false);
            } else {
                formulaBox.setValue("");
            }
        }
    }

    private void commitLedgerCellEdit() {
        if (!hasValidSelectedLedgerCell() || formulaBox == null) {
            return;
        }
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Op", "cell");
        cfg.putInt("Col", localEditCol);
        cfg.putInt("Row", localEditRow);
        cfg.putString("Val", formulaBox.getValue());
        PacketDistributor.sendToServer(new ModuleConfigPayload(be.getBlockPos(), 0, "touchscreen_ledger", cfg));
        playLocalClick(1.25f);
    }

    private void toggleSelectedCellCheckbox() {
        if (!hasValidSelectedLedgerCell()) {
            return;
        }
        var curSpec = be.getDocument().ledger().cellSpec(localEditCol, localEditRow);
        boolean nextChecked = !curSpec.checkbox() || !curSpec.isChecked();
        if (formulaBox != null) {
            formulaBox.setValue(nextChecked ? "[X]" : "[ ]");
        }
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Op", "toggle_cb");
        cfg.putInt("Col", localEditCol);
        cfg.putInt("Row", localEditRow);
        PacketDistributor.sendToServer(new ModuleConfigPayload(be.getBlockPos(), 0, "touchscreen_ledger", cfg));
        playLocalClick(1.15f);
    }

    private void cycleSelectedCellOutputBinding() {
        if (!hasValidSelectedLedgerCell()) {
            return;
        }
        int cur = be.getDocument().ledger().boundOutputChannel(localEditCol, localEditRow);
        int next = (cur + 1) % (BentoCanvasLayout.MAX_CHANNELS + 1);
        if (bindOutBtn != null) {
            bindOutBtn.setMessage(Component.literal(next > 0 ? ("O:" + next) : "O:-"));
        }
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Op", "bind_out");
        cfg.putInt("Col", localEditCol);
        cfg.putInt("Row", localEditRow);
        cfg.putInt("OutCh", next);
        PacketDistributor.sendToServer(new ModuleConfigPayload(be.getBlockPos(), 0, "touchscreen_ledger", cfg));
        playLocalClick(1.15f);
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        CanvasDocument doc = be.getDocument();
        BentoPage page = doc.page(localPage);
        String spanSuffix = (be.getSpanWidth() > 1 || be.getSpanHeight() > 1)
                ? (" [" + be.getSpanWidth() + "×" + be.getSpanHeight() + "]")
                : "";
        String header = (doc.title().isEmpty()
                ? title.getString()
                : doc.title() + " · P" + (localPage + 1)) + spanSuffix;
        graphics.drawString(font, header, left + 8, top + 6, 0xFFFBBF24, false);

        graphics.fill(canvasX - 1, canvasY - 1, canvasX + canvasW + 1, canvasY + canvasH + 1, 0xFF0A0F18);
        graphics.renderOutline(canvasX - 1, canvasY - 1, canvasW + 2, canvasH + 2, 0xFF475569);

        double cellW = (double) canvasW / BentoCanvasLayout.GRID_SIZE;
        double cellH = (double) canvasH / BentoCanvasLayout.GRID_SIZE;
        int themeRgb = be.getAccentRgb() & 0xFFFFFF;
        for (BentoWidget w : page.widgets()) {
            int wx0 = canvasX + (int) Math.round(w.x() * cellW) + 1;
            int wy0 = canvasY + (int) Math.round(w.y() * cellH) + 1;
            int wx1 = canvasX + (int) Math.round((w.x() + w.w()) * cellW) - 1;
            int wy1 = canvasY + (int) Math.round((w.y() + w.h()) * cellH) - 1;
            boolean hovered = (activeDragWidgetId == w.id())
                    || (mouseX >= wx0 && mouseX < wx1 && mouseY >= wy0 && mouseY < wy1);
            renderWidget2D(graphics, w, wx0, wy0, wx1, wy1, themeRgb, hovered);
        }

        if (activePageHasLedger()) {
            int bx = left + 7;
            int by = top + PANEL_H - 31;
            graphics.fill(bx, by, bx + 24, by + 15, 0xFF0A0F18);
            graphics.renderOutline(bx, by, 24, 15, 0xFF475569);
            boolean valid = hasValidSelectedLedgerCell();
            String cellTag = valid
                    ? (WireScreenLedger.CellRef.colName(localEditCol) + (localEditRow + 1))
                    : "--";
            graphics.drawCenteredString(font, cellTag, bx + 12, by + 4, valid ? 0xFFFBBF24 : 0xFF64748B);
        }

        String hint = Component.translatable("screen.create_brasswire.touchscreen.focus_hint").getString();
        int maxHintW = PANEL_W - 12;
        if (font.width(hint) > maxHintW) {
            hint = font.plainSubstrByWidth(hint, maxHintW);
        }
        graphics.drawCenteredString(font, hint, left + PANEL_W / 2, top + PANEL_H - 10, 0xFF94A3B8);
    }

    private void renderWidget2D(
            GuiGraphics g, BentoWidget w, int x0, int y0, int x1, int y1, int themeRgb, boolean hovered
    ) {
        int rgb = w.accentRgb() != 0 ? w.accentRgb() : themeRgb;
        int argb = 0xFF000000 | rgb;
        int cx = (x0 + x1) / 2;
        int cy = (y0 + y1) / 2;
        int ww = Math.max(4, x1 - x0);
        int wh = Math.max(4, y1 - y0);

        g.fill(x0, y0, x1, y1, hovered ? 0xFF1F2937 : 0xFF111827);
        g.renderOutline(x0, y0, ww, wh, hovered ? 0xFFFDE68A : (0xCC000000 | rgb));

        switch (w.kind()) {
            case BUTTON -> {
                boolean active = w.action() != ButtonAction.GO_TO_PAGE
                        && be.getOutputChannel(w.channel()) >= (w.minValue() + w.maxValue()) * 0.5;
                if (active) {
                    g.fill(x0 + 2, y0 + 2, x1 - 2, y1 - 2, (0xAA << 24) | rgb);
                }
                String lbl = w.label().isEmpty() ? ("B" + w.channel()) : w.label();
                g.drawCenteredString(font, lbl, cx, cy - 4, active ? 0xFF090D16 : 0xFFF8FAFC);
            }
            case FOCUS_BUTTON -> {
                g.fill(x0 + 2, y0 + 2, x1 - 2, y1 - 2, 0x5538BDF8);
                g.drawCenteredString(font, "×", cx, cy - 4, 0xFFE0F2FE);
            }
            case SLIDER -> {
                double val = (previewSliderWidgetId == w.id()) ? previewSliderValue : be.getOutputChannel(w.channel());
                double norm = w.valueToNorm(val);
                if (w.w() >= w.h()) {
                    int ty0 = cy - 3;
                    int ty1 = cy + 3;
                    g.fill(x0 + 6, ty0, x1 - 6, ty1, 0xFF1E293B);
                    int kx = (int) (x0 + 6 + (ww - 12) * norm);
                    g.fill(x0 + 6, ty0, kx, ty1, argb);
                    g.fill(kx - 2, ty0 - 3, kx + 2, ty1 + 3, 0xFFF8FAFC);
                } else {
                    int tx0 = cx - 3;
                    int tx1 = cx + 3;
                    g.fill(tx0, y0 + 6, tx1, y1 - 6, 0xFF1E293B);
                    int ky = (int) (y1 - 6 - (wh - 12) * norm);
                    g.fill(tx0, ky, tx1, y1 - 6, argb);
                    g.fill(tx0 - 3, ky - 2, tx1 + 3, ky + 2, 0xFFF8FAFC);
                }
                if (!w.label().isEmpty()) {
                    g.drawCenteredString(font, w.label(), cx, y0 + 3, 0xFFCBD5E1);
                }
            }
            case XY_PAD -> {
                g.fill(x0 + 4, cy, x1 - 4, cy + 1, 0x66475569);
                g.fill(cx, y0 + 4, cx + 1, y1 - 4, 0x66475569);
                double tx = hasPreviewXY ? previewTouchX : be.getTouchX();
                double ty = hasPreviewXY ? previewTouchY : be.getTouchY();
                int px = (int) (x0 + 4 + (ww - 8) * BentoCanvasLayout.clamp01(tx));
                int py = (int) (y0 + 4 + (wh - 8) * BentoCanvasLayout.clamp01(1.0 - ty));
                g.fill(px - 3, py - 3, px + 3, py + 3, argb);
                if (!w.label().isEmpty()) {
                    g.drawString(font, w.label(), x0 + 4, y0 + 3, 0xFF94A3B8, false);
                }
            }
            case READOUT -> {
                String lbl = w.label().isEmpty() ? ("IN " + w.channel()) : w.label();
                String val = be.getCompactInputText(w.channel());
                if (val.isEmpty()) val = String.format(Locale.ROOT, "%.1f", be.getInputNumber(w.channel()));
                g.drawString(font, lbl, x0 + 4, y0 + 3, 0xFF94A3B8, false);
                g.drawCenteredString(font, val, cx, cy, argb);
            }
            case BARGRAPH -> {
                double norm = w.valueToNorm(be.getInputNumber(w.channel()));
                g.fill(x0 + 4, y0 + 4, x1 - 4, y1 - 4, 0xFF1E293B);
                if (w.w() >= w.h()) {
                    int fx = (int) (x0 + 4 + (ww - 8) * norm);
                    g.fill(x0 + 4, y0 + 4, fx, y1 - 4, argb);
                } else {
                    int fy = (int) (y1 - 4 - (wh - 8) * norm);
                    g.fill(x0 + 4, fy, x1 - 4, y1 - 4, argb);
                }
                if (!w.label().isEmpty()) {
                    g.drawCenteredString(font, w.label(), cx, cy - 4, 0xFFF8FAFC);
                }
            }
            case LAMP -> {
                boolean lit = be.getInputNumber(w.channel()) > 0.5;
                g.fill(x0 + 3, y0 + 3, x1 - 3, y1 - 3, lit ? argb : 0xFF1E293B);
                if (!w.label().isEmpty()) {
                    g.drawCenteredString(font, w.label(), cx, cy - 4, lit ? 0xFF090D16 : 0xFFCBD5E1);
                }
            }
            case TERMINAL -> renderWrappedScrollText2D(
                    g, w, be.getScreenFeed(),
                    w.label().isEmpty() ? "TERMINAL" : w.label(),
                    "TERMINAL EMPTY",
                    x0, y0, x1, y1, argb
            );
            case TEXT_BOX -> renderWrappedScrollText2D(
                    g, w, be.resolveTextBoxContent(w),
                    w.label(),
                    "TEXT IN " + w.channel(),
                    x0, y0, x1, y1, argb
            );
            case CAMERA_LINK -> {
                String txt = be.isCameraLinked()
                        ? Component.translatable("screen.create_brasswire.touchscreen.cam_ready").getString()
                        : Component.translatable("screen.create_brasswire.touchscreen.cam_none").getString();
                g.drawCenteredString(font, txt, cx, cy - 4, be.isCameraLinked() ? 0xFF38BDF8 : 0xFF64748B);
            }
            case LEDGER -> renderLedger2D(g, w, x0, y0, x1, y1, rgb, argb);
        }
    }

    private void renderLedger2D(
            GuiGraphics g,
            BentoWidget w,
            int x0,
            int y0,
            int x1,
            int y1,
            int rgb,
            int argb
    ) {
        var vp = be.computeLedgerViewport(w);
        var snap = be.getLedgerSnapshot();
        float totalVW = Math.max(1.0f, vp.headerColW() + vp.visibleCols() * vp.cellW() + vp.vScrollW());
        float totalVH = Math.max(1.0f, vp.headerRowH() + vp.visibleRows() * vp.cellH() + vp.hScrollH());
        float sx = (x1 - x0) / totalVW;
        float sy = (y1 - y0) / totalVH;

        int gridX0 = x0 + Math.round(vp.headerColW() * sx);
        int gridY0 = y0 + Math.round(vp.headerRowH() * sy);
        int gridX1 = x0 + Math.round((vp.headerColW() + vp.visibleCols() * vp.cellW()) * sx);
        int gridY1 = y0 + Math.round((vp.headerRowH() + vp.visibleRows() * vp.cellH()) * sy);
        int selCol = localEditCol >= 0 ? localEditCol : (snap.selectedCol1Based() - 1);
        int selRow = localEditRow >= 0 ? localEditRow : (snap.selectedRow1Based() - 1);

        g.enableScissor(x0 + 1, y0 + 1, x1 - 1, y1 - 1);
        if (vp.showHeaders()) {
            g.fill(x0, y0, gridX1, gridY0, 0xFF1E293B);
            g.fill(x0, gridY0, gridX0, gridY1, 0xFF1E293B);
            g.drawCenteredString(font, "#", (x0 + gridX0) / 2, y0 + Math.max(1, (gridY0 - y0 - 8) / 2), 0xFF64748B);
            for (int vc = 0; vc < vp.visibleCols(); vc++) {
                int col = vp.scrollCol() + vc;
                int cx0 = x0 + Math.round((vp.headerColW() + vc * vp.cellW()) * sx);
                int cx1 = x0 + Math.round((vp.headerColW() + (vc + 1) * vp.cellW()) * sx);
                int colColor = (col == selCol) ? argb : 0xFFCBD5E1;
                g.drawCenteredString(font, com.exotria.createbrasswire.core.screen.WireScreenLedger.CellRef.colName(col),
                        (cx0 + cx1) / 2, y0 + Math.max(1, (gridY0 - y0 - 8) / 2), colColor);
            }
            for (int vr = 0; vr < vp.visibleRows(); vr++) {
                int row = vp.scrollRow() + vr;
                int cy0 = y0 + Math.round((vp.headerRowH() + vr * vp.cellH()) * sy);
                int cy1 = y0 + Math.round((vp.headerRowH() + (vr + 1) * vp.cellH()) * sy);
                int rowColor = (row == selRow) ? argb : 0xFF94A3B8;
                g.drawCenteredString(font, Integer.toString(row + 1),
                        (x0 + gridX0) / 2, cy0 + Math.max(1, (cy1 - cy0 - 8) / 2), rowColor);
            }
        }

        for (int vr = 0; vr < vp.visibleRows(); vr++) {
            int row = vp.scrollRow() + vr;
            int cy0 = y0 + Math.round((vp.headerRowH() + vr * vp.cellH()) * sy);
            int cy1 = y0 + Math.round((vp.headerRowH() + (vr + 1) * vp.cellH()) * sy);
            for (int vc = 0; vc < vp.visibleCols(); vc++) {
                int col = vp.scrollCol() + vc;
                int cx0 = x0 + Math.round((vp.headerColW() + vc * vp.cellW()) * sx);
                int cx1 = x0 + Math.round((vp.headerColW() + (vc + 1) * vp.cellW()) * sx);
                int cw = Math.max(2, cx1 - cx0);
                int ch = Math.max(2, cy1 - cy0);
                var cell = snap.cell(col, row);
                boolean selected = (col == selCol && row == selRow);

                int cellBg;
                if (cell.error() != com.exotria.createbrasswire.core.screen.WireScreenLedger.CellError.NONE) {
                    cellBg = 0xFF450A0A;
                } else if (selected) {
                    cellBg = (0x55 << 24) | rgb;
                } else {
                    cellBg = (row % 2 == 0) ? 0xFF0F172A : 0xFF162032;
                }
                g.fill(cx0, cy0, cx1, cy1, cellBg);
                g.renderOutline(cx0, cy0, cw, ch, selected ? 0xFFFDE68A : 0xFF334155);

                if (cell.checkbox()) {
                    int boxSz = Math.max(6, Math.min(10, Math.min(cw, ch) - 4));
                    int bx0 = cx0 + (cw - boxSz) / 2;
                    int by0 = cy0 + (ch - boxSz) / 2;
                    g.renderOutline(bx0, by0, boxSz, boxSz, argb);
                    if (cell.checked()) {
                        g.fill(bx0 + 1, by0 + 1, bx0 + boxSz - 1, by0 + boxSz - 1, argb);
                        g.drawCenteredString(font, "X", cx0 + cw / 2, cy0 + (ch - 8) / 2, 0xFF090D16);
                    }
                } else if (!cell.displayText().isEmpty()) {
                    int txtColor = cell.error() != com.exotria.createbrasswire.core.screen.WireScreenLedger.CellError.NONE
                            ? 0xFFF87171
                            : (cell.formula() ? argb : 0xFFF1F5F9);
                    String txt = font.plainSubstrByWidth(cell.displayText(), Math.max(4, cw - 4));
                    g.drawCenteredString(font, txt, cx0 + cw / 2, cy0 + (ch - 8) / 2, txtColor);
                }

                if (cell.boundOutChannel() > 0) {
                    g.fill(cx1 - 4, cy0 + 1, cx1 - 1, cy0 + 4, 0xFFF59E0B);
                }
            }
        }

        if (vp.needsVScroll()) {
            g.fill(gridX1 + 1, gridY0, x1 - 1, gridY1, 0xFF1E293B);
            int trackH = Math.max(6, gridY1 - gridY0 - 4);
            int thumbH = Math.max(6, Math.round(trackH * ((float) vp.visibleRows() / vp.totalRows())));
            float maxSr = Math.max(1.0f, vp.totalRows() - vp.visibleRows());
            int thumbTop = gridY0 + 2 + Math.round((trackH - thumbH) * (vp.scrollRow() / maxSr));
            g.fill(gridX1 + 2, thumbTop, x1 - 2, thumbTop + thumbH, argb);
        }
        if (vp.needsHScroll()) {
            g.fill(gridX0, gridY1 + 1, gridX1, y1 - 1, 0xFF1E293B);
            int trackW = Math.max(6, gridX1 - gridX0 - 4);
            int thumbW = Math.max(6, Math.round(trackW * ((float) vp.visibleCols() / vp.totalCols())));
            float maxSc = Math.max(1.0f, vp.totalCols() - vp.visibleCols());
            int thumbLeft = gridX0 + 2 + Math.round((trackW - thumbW) * (vp.scrollCol() / maxSc));
            g.fill(thumbLeft, gridY1 + 2, thumbLeft + thumbW, y1 - 2, argb);
        }
        g.disableScissor();
    }

    private int scrollKey(int page, int widgetId) {
        return (BentoCanvasLayout.clampInt(page, 0, BentoCanvasLayout.MAX_PAGES - 1) << 8) | (widgetId & 0xFF);
    }

    private int getLocalScroll(BentoWidget w) {
        int key = scrollKey(localPage, w.id());
        return localScrollOffsets.computeIfAbsent(key, k -> be.getWidgetScrollOffset(localPage, w.id()));
    }

    private int scrollLocalBy(BentoWidget w, int deltaLines) {
        String raw = w.kind() == WidgetKind.TEXT_BOX ? be.resolveTextBoxContent(w) : be.getScreenFeed();
        int cols = BentoCanvasLayout.estimateCharsPerLine(w.w(), 0.58, be.getSpanWidth(), be.getSpanHeight(), be.getDocument().scaleMode());
        List<String> wrapped = BentoCanvasLayout.wrapText(raw, cols);
        boolean hasHeader = (w.kind() == WidgetKind.TERMINAL || !w.label().isEmpty()) && w.h() >= 2;
        int visible = BentoCanvasLayout.estimateVisibleLines(w.h(), hasHeader, 6.8, be.getSpanWidth(), be.getSpanHeight(), be.getDocument().scaleMode());
        int next = BentoCanvasLayout.clampScrollOffset(getLocalScroll(w) + deltaLines, wrapped.size(), visible);
        localScrollOffsets.put(scrollKey(localPage, w.id()), next);
        return next;
    }

    private void renderWrappedScrollText2D(
            GuiGraphics g,
            BentoWidget w,
            String rawContent,
            String header,
            String emptyPlaceholder,
            int x0, int y0, int x1, int y1,
            int argb
    ) {
        int wh = Math.max(4, y1 - y0);
        boolean hasHeader = header != null && !header.isEmpty() && wh >= 24;
        int textTop = y0 + (hasHeader ? 14 : 3);

        g.enableScissor(x0 + 1, y0 + 1, x1 - 1, y1 - 1);
        if (hasHeader) {
            g.drawString(font, header, x0 + 4, y0 + 3, 0xFF94A3B8, false);
            g.fill(x0 + 2, y0 + 12, x1 - 2, y0 + 13, 0x88475569);
        }

        int cols = BentoCanvasLayout.estimateCharsPerLine(w.w(), 0.58, be.getSpanWidth(), be.getSpanHeight(), be.getDocument().scaleMode());
        List<String> wrapped = BentoCanvasLayout.wrapText(rawContent, cols);
        if (wrapped.isEmpty()) {
            g.drawCenteredString(font, emptyPlaceholder, (x0 + x1) / 2, (textTop + y1) / 2 - 4, 0xFF64748B);
            g.disableScissor();
            return;
        }

        int visible = BentoCanvasLayout.estimateVisibleLines(w.h(), hasHeader, 6.8, be.getSpanWidth(), be.getSpanHeight(), be.getDocument().scaleMode());
        int scroll = BentoCanvasLayout.clampScrollOffset(getLocalScroll(w), wrapped.size(), visible);
        boolean overflow = wrapped.size() > visible;

        int end = Math.min(wrapped.size(), scroll + visible);
        for (int i = scroll; i < end; i++) {
            int ly = textTop + (i - scroll) * 10;
            if (ly + 8 > y1 - 2) {
                break;
            }
            g.drawString(font, wrapped.get(i), x0 + 4, ly, argb, false);
        }

        if (overflow) {
            int trackTop = textTop;
            int trackBot = y1 - 3;
            int trackH = Math.max(6, trackBot - trackTop);
            g.fill(x1 - 5, trackTop, x1 - 2, trackBot, 0xFF1E293B);
            int thumbH = Math.max(6, Math.round(trackH * ((float) visible / wrapped.size())));
            float maxScroll = Math.max(1.0f, wrapped.size() - visible);
            int thumbTop = trackTop + Math.round((trackH - thumbH) * (scroll / maxScroll));
            g.fill(x1 - 5, thumbTop, x1 - 2, thumbTop + thumbH, argb);
        }
        g.disableScissor();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= canvasX && mouseX < canvasX + canvasW && mouseY >= canvasY && mouseY < canvasY + canvasH) {
            double u = (mouseX - canvasX) / canvasW;
            double v = (mouseY - canvasY) / canvasH;
            HitResult hr = BentoCanvasLayout.hitTest(be.getDocument().page(localPage), u, v);
            if (hr != null && (hr.widget().kind() == WidgetKind.TEXT_BOX || hr.widget().kind() == WidgetKind.TERMINAL)) {
                int delta = scrollY > 0 ? -1 : 1;
                scrollLocalBy(hr.widget(), delta);
                return true;
            }
            if (hr != null && hr.widget().kind() == WidgetKind.LEDGER) {
                var vp = be.computeLedgerViewport(hr.widget());
                if ((hasShiftDown() || Math.abs(scrollX) > Math.abs(scrollY)) && vp.needsHScroll()) {
                    double targetU = (scrollX > 0 || scrollY > 0) ? 0.20 : 0.80;
                    PacketDistributor.sendToServer(new TouchscreenInteractPayload(
                            be.getBlockPos(), localPage, hr.widget().id(), targetU, 0.99
                    ));
                } else if (vp.needsVScroll()) {
                    double targetV = scrollY > 0 ? 0.20 : 0.80;
                    PacketDistributor.sendToServer(new TouchscreenInteractPayload(
                            be.getBlockPos(), localPage, hr.widget().id(), 0.99, targetV
                    ));
                }
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (mouseX < canvasX || mouseX >= canvasX + canvasW || mouseY < canvasY || mouseY >= canvasY + canvasH) {
            return false;
        }
        double u = (mouseX - canvasX) / canvasW;
        double v = (mouseY - canvasY) / canvasH;
        HitResult hr = BentoCanvasLayout.hitTest(be.getDocument().page(localPage), u, v);
        if (hr == null) {
            return false;
        }
        BentoWidget w = hr.widget();
        if (w.kind() == WidgetKind.FOCUS_BUTTON) {
            onClose();
            return true;
        }
        if (w.kind() == WidgetKind.CAMERA_LINK) {
            return true; // Placeholder host for Priority 5A Periscope focus overlay
        }
        // Keep Focus-mode reading & scrolling strictly player-local (never pulses Touched or disturbs other readers)
        if (w.kind() == WidgetKind.TEXT_BOX) {
            int delta = BentoCanvasLayout.classifyTextBoxScrollDelta(hr.localU(), hr.localV());
            if (delta != 0) {
                scrollLocalBy(w, delta * 2);
                playLocalClick(1.15f);
            }
            return true;
        }
        if (w.kind() == WidgetKind.TERMINAL) {
            int delta = BentoCanvasLayout.classifyTerminalScrollDelta(hr.localU(), hr.localV());
            if (delta != 0) {
                scrollLocalBy(w, delta * 2);
                playLocalClick(1.15f);
                return true;
            }
        }
        if (w.kind() == WidgetKind.LEDGER) {
            var hit = WireScreenLedger.hitTestTouch(be.computeLedgerViewport(w), hr.localU(), hr.localV());
            if (hit.kind() == WireScreenLedger.TouchHitKind.CELL) {
                boolean switched = (hit.col() != localEditCol || hit.row() != localEditRow);
                localEditCol = hit.col();
                localEditRow = hit.row();
                refreshLedgerEditorControls(switched);
                if (formulaBox != null) {
                    setFocused(formulaBox);
                    formulaBox.setFocused(true);
                }
            }
        }
        if (w.kind() == WidgetKind.BUTTON && w.action() == ButtonAction.GO_TO_PAGE) {
            localPage = BentoCanvasLayout.clampInt(w.targetPage(), 0, BentoCanvasLayout.MAX_PAGES - 1);
            activeDragWidgetId = -1;
            previewSliderWidgetId = -1;
            hasPreviewXY = false;
            init();
        } else if (w.kind() == WidgetKind.SLIDER || w.kind() == WidgetKind.XY_PAD) {
            activeDragWidgetId = w.id();
            lastDragSendMs = Util.getMillis();
            updateDragPreview(w, hr.localU(), hr.localV());
        }

        PacketDistributor.sendToServer(new TouchscreenInteractPayload(
                be.getBlockPos(), localPage, w.id(), hr.localU(), hr.localV()
        ));
        playLocalClick(1.25f);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (formulaBox != null && formulaBox.isFocused()
                && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            commitLedgerCellEdit();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && activeDragWidgetId > 0) {
            BentoWidget w = be.getDocument().page(localPage).findById(activeDragWidgetId);
            if (w != null && (w.kind() == WidgetKind.SLIDER || w.kind() == WidgetKind.XY_PAD)) {
                double[] luv = computeClampedWidgetUv(w, mouseX, mouseY);
                updateDragPreview(w, luv[0], luv[1]);
                long now = Util.getMillis();
                if (now - lastDragSendMs >= DRAG_PACKET_INTERVAL_MS) {
                    lastDragSendMs = now;
                    PacketDistributor.sendToServer(new TouchscreenInteractPayload(
                            be.getBlockPos(), localPage, w.id(), luv[0], luv[1]
                    ));
                }
                return true;
            }
            activeDragWidgetId = -1;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && activeDragWidgetId > 0) {
            BentoWidget w = be.getDocument().page(localPage).findById(activeDragWidgetId);
            activeDragWidgetId = -1;
            previewSliderWidgetId = -1;
            hasPreviewXY = false;
            if (w != null && (w.kind() == WidgetKind.SLIDER || w.kind() == WidgetKind.XY_PAD)) {
                double[] luv = computeClampedWidgetUv(w, mouseX, mouseY);
                PacketDistributor.sendToServer(new TouchscreenInteractPayload(
                        be.getBlockPos(), localPage, w.id(), luv[0], luv[1]
                ));
                return true;
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private double[] computeClampedWidgetUv(BentoWidget w, double mouseX, double mouseY) {
        double cellW = (double) canvasW / BentoCanvasLayout.GRID_SIZE;
        double cellH = (double) canvasH / BentoCanvasLayout.GRID_SIZE;
        double wx0 = canvasX + w.x() * cellW;
        double wy0 = canvasY + w.y() * cellH;
        double ww = Math.max(1.0, w.w() * cellW);
        double wh = Math.max(1.0, w.h() * cellH);
        return new double[]{
                BentoCanvasLayout.clamp01((mouseX - wx0) / ww),
                BentoCanvasLayout.clamp01((mouseY - wy0) / wh)
        };
    }

    private void updateDragPreview(BentoWidget w, double localU, double localV) {
        if (w.kind() == WidgetKind.SLIDER) {
            previewSliderWidgetId = w.id();
            previewSliderValue = BentoCanvasLayout.computeSliderValue(w, localU, localV);
        } else if (w.kind() == WidgetKind.XY_PAD) {
            hasPreviewXY = true;
            previewTouchX = localU;
            previewTouchY = 1.0 - localV;
        }
    }

    private void playLocalClick(float pitch) {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.3f, pitch);
        }
    }
}
