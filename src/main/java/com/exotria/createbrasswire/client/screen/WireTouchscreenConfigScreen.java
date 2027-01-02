package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.screen.BentoCanvasNbt;
import com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoPage;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoWidget;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.ButtonAction;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.CanvasDocument;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PanelStyle;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.WidgetKind;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/**
 * Localized {@code [Simple | Adv]} Bento {@code 12 × 12} touchscreen configuration screen
 * ({@code 348 × 224 px}, GUI Scale 3 safe).
 *
 * <ul>
 *     <li><b>Simple:</b> 4 one-click presets, Style (CRT / HUD Glass), Depth (Back / Mid / Front),
 *         Phosphor Theme, HUD Glass Tint & Opacity, Lock Page to Wire, and Panel Title.</li>
 *     <li><b>Adv:</b> Interactive {@code 144 × 144 px} {@code 12 × 12} canvas editor supporting
 *         drag-to-create, drag-to-move, and corner/Shift drag-to-resize, {@code P1..P4} page tabs,
 *         and a full property inspector ({@code Label}, {@code Type}, {@code Channel}, {@code Color},
 *         {@code Action}/{@code Target Page}, and {@code Min}/{@code Max} range).</li>
 * </ul>
 */
public class WireTouchscreenConfigScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 348;
    private static final int PANEL_H = 224;
    private static final int GRID_PX = 144;
    private static final int CELL_PX = GRID_PX / BentoCanvasLayout.GRID_SIZE; // 12px

    private static final int[] WIDGET_ACCENT_PRESETS = {
            0x000000, // 0 = follow panel theme
            0x22C55E, // Emerald
            0x38BDF8, // Cyan
            0xF59E0B, // Amber
            0xEF4444, // Crimson
            0xA855F7, // Violet
            0xE2E8F0  // Slate
    };

    private enum GridDragMode {
        NONE,
        CREATE_NEW,
        MOVE_EXISTING,
        RESIZE_EXISTING
    }

    private final WireTouchscreenBlockEntity be;
    private final String advKey;
    private CanvasDocument draft;
    private int editPage = 0;
    private int selectedWidgetId = -1;

    private int left;
    private int top;
    private int gridX;
    private int gridY;

    // Grid drag state in Adv editor
    private GridDragMode dragMode = GridDragMode.NONE;
    private int dragStartCx = 0;
    private int dragStartCy = 0;
    private int dragCurCx = 0;
    private int dragCurCy = 0;
    private int dragGrabOffsetX = 0;
    private int dragGrabOffsetY = 0;

    private EditBox titleBox;
    private EditBox widgetLabelBox;
    private EditBox minBox;
    private EditBox maxBox;

    public WireTouchscreenConfigScreen(WireTouchscreenBlockEntity be) {
        super(Component.translatable("screen.create_brasswire.touchscreen.config_title"));
        this.be = be;
        this.advKey = nodeAdvMemoryKey(be.getBlockPos(), 0);
        this.draft = be.getDocument();
        this.editPage = be.getActivePage();
    }

    @Override
    protected void init() {
        clearWidgets();
        left = (width - PANEL_W) / 2;
        top = Math.max(4, (height - PANEL_H) / 2);
        gridX = left + 12;
        gridY = top + 40;

        boolean adv = isAdvancedMode(advKey);
        addSimpleAdvToggle(left + PANEL_W - 60, top + 3, 52, 14, advKey, false, this::init);

        if (!adv) {
            initSimpleMode();
        } else {
            initAdvancedMode();
        }

        int btnY = top + PANEL_H - 24;
        addRenderableWidget(Button.builder(
                Component.translatable("gui.cancel"),
                btn -> onClose()
        ).bounds(left + PANEL_W - 126, btnY, 56, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.save"),
                btn -> saveAndClose()
        ).bounds(left + PANEL_W - 66, btnY, 56, 18).build());
    }

    private void initSimpleMode() {
        int x0 = left + 12;
        int colW = 158;
        int y = top + 32;

        titleBox = new EditBox(font, x0, y, 220, 15, Component.translatable("screen.create_brasswire.touchscreen.label"));
        titleBox.setMaxLength(BentoCanvasLayout.MAX_LABEL_LEN);
        titleBox.setValue(draft.title());
        titleBox.setResponder(v -> draft = draft.withTitle(v));
        addRenderableWidget(titleBox);

        int py = top + 61;
        addPresetBtn(x0, py, colW, 16, "screen.create_brasswire.touchscreen.preset_buttons", BentoCanvasLayout::presetFourButtons);
        addPresetBtn(x0 + colW + 8, py, colW, 16, "screen.create_brasswire.touchscreen.preset_radar", BentoCanvasLayout::presetRadarAndControls);
        addPresetBtn(x0, py + 18, colW, 16, "screen.create_brasswire.touchscreen.preset_telemetry", BentoCanvasLayout::presetTelemetryConsole);
        addPresetBtn(x0 + colW + 8, py + 18, colW, 16, "screen.create_brasswire.touchscreen.preset_terminal", BentoCanvasLayout::presetCompanionTerminal);
        addPresetBtn(x0, py + 36, colW * 2 + 8, 16, "screen.create_brasswire.touchscreen.preset_ledger", BentoCanvasLayout::presetLedgerSheet);

        int sy = top + 119;
        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.style_btn", draft.style().displayName()),
                btn -> { draft = draft.withStyle(draft.style().next()); init(); }
        ).bounds(x0, sy, colW, 17).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.depth_btn", draft.depth().displayName()),
                btn -> { draft = draft.withDepth(draft.depth().next()); init(); }
        ).bounds(x0 + colW + 8, sy, colW, 17).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.theme_btn", draft.theme().displayName()),
                btn -> {
                    WireScreenLayout.PhosphorTheme[] themes = WireScreenLayout.PhosphorTheme.values();
                    WireScreenLayout.PhosphorTheme next = themes[(draft.theme().ordinal() + 1) % themes.length];
                    draft = draft.withTheme(next);
                    init();
                }
        ).bounds(x0, sy + 20, colW, 17).build());

        Component lockVal = Component.translatable(draft.lockPageToWire()
                ? "screen.create_brasswire.touchscreen.on"
                : "screen.create_brasswire.touchscreen.off");
        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.lock_page_btn", lockVal),
                btn -> { draft = draft.withLockPageToWire(!draft.lockPageToWire()); init(); }
        ).bounds(x0 + colW + 8, sy + 20, colW, 17).build());

        if (draft.style() == PanelStyle.HUD_GLASS) {
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.create_brasswire.touchscreen.tint_btn",
                            String.format(Locale.ROOT, "#%06X", draft.glassTintRgb())),
                    btn -> {
                        int[] presets = BentoCanvasLayout.TINT_PRESETS;
                        int idx = 0;
                        for (int i = 0; i < presets.length; i++) {
                            if (presets[i] == draft.glassTintRgb()) { idx = (i + 1) % presets.length; break; }
                        }
                        draft = draft.withTint(presets[idx], draft.glassOpacityPct());
                        init();
                    }
            ).bounds(x0, sy + 40, colW, 17).build());

            addRenderableWidget(Button.builder(
                    Component.translatable("screen.create_brasswire.touchscreen.opacity_btn", draft.glassOpacityPct()),
                    btn -> {
                        int nextOp = draft.glassOpacityPct() + 10;
                        if (nextOp > BentoCanvasLayout.MAX_GLASS_OPACITY_PCT) nextOp = 5;
                        draft = draft.withTint(draft.glassTintRgb(), nextOp);
                        init();
                    }
            ).bounds(x0 + colW + 8, sy + 40, colW, 17).build());
        }

        int btnY = top + PANEL_H - 24;
        Component spanVal = Component.translatable(draft.autoSpan()
                ? "screen.create_brasswire.touchscreen.on"
                : "screen.create_brasswire.touchscreen.off");
        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.auto_span_btn", spanVal),
                btn -> { draft = draft.withAutoSpan(!draft.autoSpan()); init(); }
        ).bounds(left + 12, btnY, 98, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.scale_btn", draft.scaleMode().displayName()),
                btn -> { draft = draft.withScaleMode(draft.scaleMode().next()); init(); }
        ).bounds(left + 114, btnY, 100, 18).build());
    }

    private void addPresetBtn(int x, int y, int w, int h, String key, java.util.function.Supplier<CanvasDocument> factory) {
        addRenderableWidget(Button.builder(
                Component.translatable(key),
                btn -> {
                    CanvasDocument preset = factory.get();
                    draft = preset
                            .withStyle(draft.style())
                            .withDepth(draft.depth())
                            .withTint(draft.glassTintRgb(), draft.glassOpacityPct())
                            .withLockPageToWire(draft.lockPageToWire())
                            .withAutoSpan(draft.autoSpan())
                            .withScaleMode(draft.scaleMode());
                    selectedWidgetId = -1;
                    init();
                }
        ).bounds(x, y, w, h).build());
    }

    private void initAdvancedMode() {
        for (int p = 0; p < BentoCanvasLayout.MAX_PAGES; p++) {
            final int pageIdx = p;
            String pLabel = (editPage == p ? "[" : "") + "P" + (p + 1) + (editPage == p ? "]" : "");
            addRenderableWidget(Button.builder(
                    Component.literal(pLabel),
                    btn -> { editPage = pageIdx; selectedWidgetId = -1; init(); }
            ).bounds(gridX + p * 36, top + 20, 34, 16).build());
        }

        int ix = gridX + GRID_PX + 10;
        int iw = PANEL_W - (ix - left) - 10; // 172px
        int iy = top + 20;

        BentoWidget sel = draft.page(editPage).findById(selectedWidgetId);
        if (sel == null) {
            return;
        }

        widgetLabelBox = new EditBox(font, ix, iy + 10, iw, 15, Component.translatable("screen.create_brasswire.touchscreen.widget_label"));
        widgetLabelBox.setMaxLength(BentoCanvasLayout.MAX_LABEL_LEN);
        widgetLabelBox.setValue(sel.label());
        widgetLabelBox.setResponder(v -> {
            BentoWidget cur = currentSelected();
            if (cur != null) {
                updateSelected(new BentoWidget(
                        cur.id(), cur.kind(), cur.x(), cur.y(), cur.w(), cur.h(),
                        v, cur.channel(), cur.action(), cur.targetPage(),
                        cur.minValue(), cur.maxValue(), cur.accentRgb()
                ));
            }
        });
        addRenderableWidget(widgetLabelBox);

        int typeW = iw - 62;
        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.type_btn", sel.kind().displayName()),
                btn -> {
                    BentoWidget cur = currentSelected();
                    if (cur != null) {
                        WidgetKind nk = cur.kind().next();
                        double nMax = (nk == WidgetKind.SLIDER || nk == WidgetKind.BARGRAPH || nk == WidgetKind.READOUT)
                                && Math.abs(cur.maxValue() - 1.0) < 1e-6 && Math.abs(cur.minValue()) < 1e-6
                                ? 100.0
                                : cur.maxValue();
                        updateSelected(new BentoWidget(
                                cur.id(), nk, cur.x(), cur.y(), cur.w(), cur.h(),
                                cur.label(), cur.channel(), cur.action(), cur.targetPage(),
                                cur.minValue(), nMax, cur.accentRgb()
                        ));
                        init();
                    }
                }
        ).bounds(ix, iy + 29, typeW, 16).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.channel_btn", sel.channel()),
                btn -> {
                    BentoWidget cur = currentSelected();
                    if (cur != null) {
                        int nextCh = (cur.channel() % BentoCanvasLayout.MAX_CHANNELS) + 1;
                        updateSelected(new BentoWidget(
                                cur.id(), cur.kind(), cur.x(), cur.y(), cur.w(), cur.h(),
                                cur.label(), nextCh, cur.action(), cur.targetPage(),
                                cur.minValue(), cur.maxValue(), cur.accentRgb()
                        ));
                        init();
                    }
                }
        ).bounds(ix + typeW + 4, iy + 29, 58, 16).build());

        Component colorLabel = sel.accentRgb() == 0
                ? Component.translatable("screen.create_brasswire.touchscreen.color_theme")
                : Component.literal(String.format(Locale.ROOT, "#%06X", sel.accentRgb()));
        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.color_btn", colorLabel),
                btn -> {
                    BentoWidget cur = currentSelected();
                    if (cur != null) {
                        int nextRgb = nextAccentPreset(cur.accentRgb());
                        updateSelected(new BentoWidget(
                                cur.id(), cur.kind(), cur.x(), cur.y(), cur.w(), cur.h(),
                                cur.label(), cur.channel(), cur.action(), cur.targetPage(),
                                cur.minValue(), cur.maxValue(), nextRgb
                        ));
                        init();
                    }
                }
        ).bounds(ix, iy + 48, iw, 16).build());

        int nextRowY = iy + 67;
        if (sel.kind() == WidgetKind.BUTTON) {
            int actW = sel.action() == ButtonAction.GO_TO_PAGE ? (iw - 62) : iw;
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.create_brasswire.touchscreen.action_btn", sel.action().displayName()),
                    btn -> {
                        BentoWidget cur = currentSelected();
                        if (cur != null) {
                            updateSelected(new BentoWidget(
                                    cur.id(), cur.kind(), cur.x(), cur.y(), cur.w(), cur.h(),
                                    cur.label(), cur.channel(), cur.action().next(), cur.targetPage(),
                                    cur.minValue(), cur.maxValue(), cur.accentRgb()
                            ));
                            init();
                        }
                    }
            ).bounds(ix, nextRowY, actW, 16).build());

            if (sel.action() == ButtonAction.GO_TO_PAGE) {
                addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.touchscreen.target_page_btn", sel.targetPage() + 1),
                        btn -> {
                            BentoWidget cur = currentSelected();
                            if (cur != null) {
                                int nextP = (cur.targetPage() + 1) % BentoCanvasLayout.MAX_PAGES;
                                updateSelected(new BentoWidget(
                                        cur.id(), cur.kind(), cur.x(), cur.y(), cur.w(), cur.h(),
                                        cur.label(), cur.channel(), cur.action(), nextP,
                                        cur.minValue(), cur.maxValue(), cur.accentRgb()
                                ));
                                init();
                            }
                        }
                ).bounds(ix + actW + 4, nextRowY, 58, 16).build());
            }
            nextRowY += 19;
        }

        if (sel.kind() == WidgetKind.LEDGER) {
            int halfW = (iw - 4) / 2;
            var ledger = draft.ledger();
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.create_brasswire.touchscreen.ledger_cols_btn", ledger.cols()),
                    btn -> {
                        var cur = draft.ledger();
                        int delta = Screen.hasShiftDown() ? -1 : 1;
                        int nextCols = ((cur.cols() - 1 + delta + com.exotria.createbrasswire.core.screen.WireScreenLedger.MAX_COLS)
                                % com.exotria.createbrasswire.core.screen.WireScreenLedger.MAX_COLS) + 1;
                        draft = draft.withLedger(cur.withDimensions(nextCols, cur.rows()));
                        init();
                    }
            ).bounds(ix, nextRowY, halfW, 16).build());

            addRenderableWidget(Button.builder(
                    Component.translatable("screen.create_brasswire.touchscreen.ledger_rows_btn", ledger.rows()),
                    btn -> {
                        var cur = draft.ledger();
                        int delta = Screen.hasShiftDown() ? -1 : 1;
                        int nextRows = ((cur.rows() - 1 + delta + com.exotria.createbrasswire.core.screen.WireScreenLedger.MAX_ROWS)
                                % com.exotria.createbrasswire.core.screen.WireScreenLedger.MAX_ROWS) + 1;
                        draft = draft.withLedger(cur.withDimensions(cur.cols(), nextRows));
                        init();
                    }
            ).bounds(ix + halfW + 4, nextRowY, halfW, 16).build());

            addRenderableWidget(Button.builder(
                    Component.translatable("screen.create_brasswire.touchscreen.ledger_dec_btn", ledger.decimals()),
                    btn -> {
                        var cur = draft.ledger();
                        int nextDec = (cur.decimals() + 1) % 5;
                        draft = draft.withLedger(cur.withDecimals(nextDec));
                        init();
                    }
            ).bounds(ix, nextRowY + 19, halfW, 16).build());

            Component hdrVal = Component.translatable(ledger.showHeaders()
                    ? "screen.create_brasswire.touchscreen.on"
                    : "screen.create_brasswire.touchscreen.off");
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.create_brasswire.touchscreen.ledger_hdr_btn", hdrVal),
                    btn -> {
                        var cur = draft.ledger();
                        draft = draft.withLedger(cur.withShowHeaders(!cur.showHeaders()));
                        init();
                    }
            ).bounds(ix + halfW + 4, nextRowY + 19, halfW, 16).build());
        }

        if (supportsRangeInputs(sel)) {
            int halfW = (iw - 6) / 2;
            minBox = new EditBox(font, ix, nextRowY + 10, halfW, 15, Component.translatable("screen.create_brasswire.touchscreen.min_label"));
            minBox.setMaxLength(12);
            minBox.setValue(formatCleanDouble(sel.minValue()));
            minBox.setResponder(v -> applyRangeText(v, maxBox != null ? maxBox.getValue() : null));
            addRenderableWidget(minBox);

            maxBox = new EditBox(font, ix + halfW + 6, nextRowY + 10, halfW, 15, Component.translatable("screen.create_brasswire.touchscreen.max_label"));
            maxBox.setMaxLength(12);
            maxBox.setValue(formatCleanDouble(sel.maxValue()));
            maxBox.setResponder(v -> applyRangeText(minBox != null ? minBox.getValue() : null, v));
            addRenderableWidget(maxBox);
        }

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.delete_widget"),
                btn -> {
                    BentoPage updated = BentoCanvasLayout.removeWidget(draft.page(editPage), sel.id());
                    draft = draft.withPage(updated);
                    selectedWidgetId = -1;
                    init();
                }
        ).bounds(ix, top + PANEL_H - 46, iw, 16).build());
    }

    private static boolean supportsRangeInputs(BentoWidget w) {
        if (w == null) return false;
        if (w.kind() == WidgetKind.SLIDER || w.kind() == WidgetKind.BARGRAPH) {
            return true;
        }
        return w.kind() == WidgetKind.BUTTON && w.action() != ButtonAction.GO_TO_PAGE;
    }

    private static int nextAccentPreset(int currentRgb) {
        int clean = currentRgb & 0xFFFFFF;
        for (int i = 0; i < WIDGET_ACCENT_PRESETS.length; i++) {
            if (WIDGET_ACCENT_PRESETS[i] == clean) {
                return WIDGET_ACCENT_PRESETS[(i + 1) % WIDGET_ACCENT_PRESETS.length];
            }
        }
        return WIDGET_ACCENT_PRESETS[0];
    }

    private static String formatCleanDouble(double v) {
        if (!Double.isFinite(v)) return "0";
        if (Math.abs(v - Math.rint(v)) < 1e-6) {
            return Long.toString(Math.round(v));
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private BentoWidget currentSelected() {
        return draft.page(editPage).findById(selectedWidgetId);
    }

    private void applyRangeText(String minStr, String maxStr) {
        BentoWidget cur = currentSelected();
        if (cur == null) return;
        Double parsedMin = parseDoubleSafe(minStr);
        Double parsedMax = parseDoubleSafe(maxStr);
        double nMin = parsedMin != null ? parsedMin : cur.minValue();
        double nMax = parsedMax != null ? parsedMax : cur.maxValue();
        if (Math.abs(nMax - nMin) < 1e-6) {
            return;
        }
        updateSelected(new BentoWidget(
                cur.id(), cur.kind(), cur.x(), cur.y(), cur.w(), cur.h(),
                cur.label(), cur.channel(), cur.action(), cur.targetPage(),
                nMin, nMax, cur.accentRgb()
        ));
    }

    private static Double parseDoubleSafe(String s) {
        if (s == null) return null;
        String trimmed = s.trim();
        if (trimmed.isEmpty() || "-".equals(trimmed) || "+".equals(trimmed) || ".".equals(trimmed)) {
            return null;
        }
        try {
            double d = Double.parseDouble(trimmed);
            return Double.isFinite(d) ? d : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void updateSelected(BentoWidget updated) {
        BentoPage nextPage = BentoCanvasLayout.upsertWidget(draft.page(editPage), updated);
        draft = draft.withPage(nextPage);
    }

    private void saveAndClose() {
        PacketDistributor.sendToServer(new ModuleConfigPayload(
                be.getBlockPos(),
                0,
                "touchscreen",
                BentoCanvasNbt.writeDocument(draft)
        ));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        Component header = (be.getSpanWidth() > 1 || be.getSpanHeight() > 1)
                ? Component.literal(title.getString() + " [" + be.getSpanWidth() + "×" + be.getSpanHeight() + "]")
                : title;
        graphics.drawString(font, header, left + 10, top + 6, 0xFFFBBF24, false);

        if (!isAdvancedMode(advKey)) {
            graphics.drawString(font,
                    Component.translatable("screen.create_brasswire.touchscreen.label"),
                    left + 12, top + 21, 0xFFCBD5E1, false);
            graphics.drawString(font,
                    Component.translatable("screen.create_brasswire.touchscreen.presets_header"),
                    left + 12, top + 50, 0xFF94A3B8, false);
            return;
        }

        // Draw 12x12 snap grid
        graphics.fill(gridX, gridY, gridX + GRID_PX, gridY + GRID_PX, 0xFF0A0F18);
        for (int i = 0; i <= BentoCanvasLayout.GRID_SIZE; i++) {
            int gx = gridX + i * CELL_PX;
            int gy = gridY + i * CELL_PX;
            int col = (i % 3 == 0) ? 0xFF334155 : 0xFF1E293B;
            graphics.fill(gx, gridY, gx + 1, gridY + GRID_PX, col);
            graphics.fill(gridX, gy, gridX + GRID_PX, gy + 1, col);
        }

        BentoPage page = draft.page(editPage);
        for (BentoWidget w : page.widgets()) {
            int x0 = gridX + w.x() * CELL_PX + 1;
            int y0 = gridY + w.y() * CELL_PX + 1;
            int x1 = gridX + (w.x() + w.w()) * CELL_PX - 1;
            int y1 = gridY + (w.y() + w.h()) * CELL_PX - 1;
            boolean sel = w.id() == selectedWidgetId;
            int accent = w.accentRgb() != 0 ? w.accentRgb() : draft.theme().primaryRgb();
            graphics.fill(x0, y0, x1, y1, sel ? 0xCC1D4ED8 : 0xBB1E293B);
            graphics.renderOutline(x0, y0, Math.max(2, x1 - x0), Math.max(2, y1 - y0),
                    sel ? 0xFFFDE68A : (0xFF000000 | accent));
            if (sel) {
                // Draw bottom-right resize corner handle
                graphics.fill(x1 - 4, y1 - 4, x1, y1, 0xFFFDE68A);
            }
            String txt = w.label().isEmpty() ? w.kind().displayName() : w.label();
            int innerW = Math.max(4, (x1 - x0) - 4);
            if (font.width(txt) > innerW) {
                if (w.kind() == WidgetKind.FOCUS_BUTTON) {
                    txt = "[+]";
                }
                if (font.width(txt) > innerW) {
                    txt = innerW <= 12
                            ? font.plainSubstrByWidth(txt, innerW)
                            : font.plainSubstrByWidth(txt, Math.max(4, innerW - font.width("…"))) + "…";
                }
            }
            graphics.drawCenteredString(font, txt, (x0 + x1) / 2, (y0 + y1) / 2 - 4, 0xFFF8FAFC);
        }

        if (dragMode != GridDragMode.NONE) {
            int[] rect = computeDragPreviewRect(page);
            if (rect != null) {
                int ignoreId = dragMode == GridDragMode.CREATE_NEW ? -1 : selectedWidgetId;
                boolean valid = BentoCanvasLayout.canPlaceWidget(page, rect[0], rect[1], rect[2], rect[3], ignoreId);
                int color = valid ? 0x8822C55E : 0x88EF4444;
                graphics.fill(
                        gridX + rect[0] * CELL_PX,
                        gridY + rect[1] * CELL_PX,
                        gridX + (rect[0] + rect[2]) * CELL_PX,
                        gridY + (rect[1] + rect[3]) * CELL_PX,
                        color
                );
            }
        }

        int ix = gridX + GRID_PX + 10;
        BentoWidget sel = page.findById(selectedWidgetId);
        if (sel == null) {
            int maxHintW = Math.max(40, (left + PANEL_W - 10) - ix);
            Component dragHint = Component.translatable("screen.create_brasswire.touchscreen.drag_hint");
            Component moveHint = Component.translatable("screen.create_brasswire.touchscreen.move_resize_hint");
            graphics.drawWordWrap(font, dragHint, ix, top + 44, maxHintW, 0xFF94A3B8);
            int nextY = top + 44 + font.wordWrapHeight(dragHint, maxHintW) + 6;
            graphics.drawWordWrap(font, moveHint, ix, nextY, maxHintW, 0xFF64748B);
        } else {
            graphics.drawString(font,
                    Component.translatable("screen.create_brasswire.touchscreen.widget_label"),
                    ix, top + 20, 0xFFCBD5E1, false);
            if (sel.kind() == WidgetKind.LEDGER) {
                int maxHintW = Math.max(40, (left + PANEL_W - 10) - ix);
                graphics.drawWordWrap(font,
                        Component.translatable("screen.create_brasswire.touchscreen.ledger_edit_hint"),
                        ix, top + 129, maxHintW, 0xFF94A3B8);
            }
            if (supportsRangeInputs(sel)) {
                int rangeLabelY = sel.kind() == WidgetKind.BUTTON ? (top + 106) : (top + 87);
                int halfW = (PANEL_W - (ix - left) - 16) / 2;
                graphics.drawString(font,
                        Component.translatable("screen.create_brasswire.touchscreen.min_label"),
                        ix, rangeLabelY, 0xFF94A3B8, false);
                graphics.drawString(font,
                        Component.translatable("screen.create_brasswire.touchscreen.max_label"),
                        ix + halfW + 6, rangeLabelY, 0xFF94A3B8, false);
            }
        }

        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.touchscreen.widget_count",
                        page.widgets().size(), BentoCanvasLayout.MAX_WIDGETS_PER_PAGE),
                gridX, gridY + GRID_PX + 5, 0xFF94A3B8, false);
    }

    private int[] computeDragPreviewRect(BentoPage page) {
        if (dragMode == GridDragMode.CREATE_NEW) {
            int rx0 = Math.min(dragStartCx, dragCurCx);
            int ry0 = Math.min(dragStartCy, dragCurCy);
            int rw = Math.abs(dragCurCx - dragStartCx) + 1;
            int rh = Math.abs(dragCurCy - dragStartCy) + 1;
            return new int[]{rx0, ry0, rw, rh};
        }
        BentoWidget sel = page.findById(selectedWidgetId);
        if (sel == null) {
            return null;
        }
        if (dragMode == GridDragMode.MOVE_EXISTING) {
            int nx = BentoCanvasLayout.clampInt(dragCurCx - dragGrabOffsetX, 0, BentoCanvasLayout.GRID_SIZE - sel.w());
            int ny = BentoCanvasLayout.clampInt(dragCurCy - dragGrabOffsetY, 0, BentoCanvasLayout.GRID_SIZE - sel.h());
            return new int[]{nx, ny, sel.w(), sel.h()};
        }
        if (dragMode == GridDragMode.RESIZE_EXISTING) {
            int nw = BentoCanvasLayout.clampInt(dragCurCx - sel.x() + 1, 1, BentoCanvasLayout.GRID_SIZE - sel.x());
            int nh = BentoCanvasLayout.clampInt(dragCurCy - sel.y() + 1, 1, BentoCanvasLayout.GRID_SIZE - sel.y());
            return new int[]{sel.x(), sel.y(), nw, nh};
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (!isAdvancedMode(advKey) || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (mouseX < gridX || mouseX >= gridX + GRID_PX || mouseY < gridY || mouseY >= gridY + GRID_PX) {
            return false;
        }
        int cx = BentoCanvasLayout.clampInt((int) ((mouseX - gridX) / CELL_PX), 0, BentoCanvasLayout.GRID_SIZE - 1);
        int cy = BentoCanvasLayout.clampInt((int) ((mouseY - gridY) / CELL_PX), 0, BentoCanvasLayout.GRID_SIZE - 1);
        BentoPage page = draft.page(editPage);
        for (BentoWidget w : page.widgets()) {
            if (w.containsCell(cx, cy)) {
                boolean wasSelected = (selectedWidgetId == w.id());
                selectedWidgetId = w.id();
                if (wasSelected) {
                    boolean bottomRightCorner = (cx == w.x() + w.w() - 1) && (cy == w.y() + w.h() - 1)
                            && (w.w() > 1 || w.h() > 1);
                    dragMode = (Screen.hasShiftDown() || bottomRightCorner)
                            ? GridDragMode.RESIZE_EXISTING
                            : GridDragMode.MOVE_EXISTING;
                    dragStartCx = cx;
                    dragStartCy = cy;
                    dragCurCx = cx;
                    dragCurCy = cy;
                    dragGrabOffsetX = cx - w.x();
                    dragGrabOffsetY = cy - w.y();
                } else {
                    dragMode = GridDragMode.NONE;
                    init();
                }
                return true;
            }
        }
        dragMode = GridDragMode.CREATE_NEW;
        dragStartCx = cx;
        dragStartCy = cy;
        dragCurCx = cx;
        dragCurCy = cy;
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragMode != GridDragMode.NONE) {
            dragCurCx = BentoCanvasLayout.clampInt((int) ((mouseX - gridX) / CELL_PX), 0, BentoCanvasLayout.GRID_SIZE - 1);
            dragCurCy = BentoCanvasLayout.clampInt((int) ((mouseY - gridY) / CELL_PX), 0, BentoCanvasLayout.GRID_SIZE - 1);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragMode != GridDragMode.NONE) {
            GridDragMode finishedMode = dragMode;
            dragMode = GridDragMode.NONE;
            BentoPage page = draft.page(editPage);
            if (finishedMode == GridDragMode.CREATE_NEW) {
                int rx0 = Math.min(dragStartCx, dragCurCx);
                int ry0 = Math.min(dragStartCy, dragCurCy);
                int rw = Math.abs(dragCurCx - dragStartCx) + 1;
                int rh = Math.abs(dragCurCy - dragStartCy) + 1;
                if (BentoCanvasLayout.canPlaceWidget(page, rx0, ry0, rw, rh, -1)) {
                    int id = BentoCanvasLayout.nextWidgetId(page);
                    BentoWidget created = new BentoWidget(
                            id, WidgetKind.BUTTON, rx0, ry0, rw, rh,
                            "Btn " + id, Math.min(id, BentoCanvasLayout.MAX_CHANNELS),
                            ButtonAction.MOMENTARY, 0, 0, 1, 0
                    );
                    draft = draft.withPage(BentoCanvasLayout.upsertWidget(page, created));
                    selectedWidgetId = id;
                    init();
                }
            } else {
                BentoWidget sel = page.findById(selectedWidgetId);
                if (sel != null) {
                    int nx = sel.x();
                    int ny = sel.y();
                    int nw = sel.w();
                    int nh = sel.h();
                    if (finishedMode == GridDragMode.MOVE_EXISTING) {
                        nx = BentoCanvasLayout.clampInt(dragCurCx - dragGrabOffsetX, 0, BentoCanvasLayout.GRID_SIZE - sel.w());
                        ny = BentoCanvasLayout.clampInt(dragCurCy - dragGrabOffsetY, 0, BentoCanvasLayout.GRID_SIZE - sel.h());
                    } else if (finishedMode == GridDragMode.RESIZE_EXISTING) {
                        nw = BentoCanvasLayout.clampInt(dragCurCx - sel.x() + 1, 1, BentoCanvasLayout.GRID_SIZE - sel.x());
                        nh = BentoCanvasLayout.clampInt(dragCurCy - sel.y() + 1, 1, BentoCanvasLayout.GRID_SIZE - sel.y());
                    }
                    if ((nx != sel.x() || ny != sel.y() || nw != sel.w() || nh != sel.h())
                            && BentoCanvasLayout.canPlaceWidget(page, nx, ny, nw, nh, sel.id())) {
                        updateSelected(sel.withRect(nx, ny, nw, nh));
                        init();
                    }
                }
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }
}
