package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.screen.BentoCanvasNbt;
import com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoPage;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoWidget;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.ButtonAction;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.CanvasDocument;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PanelStyle;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PlacementDepth;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.WidgetKind;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * {@code [Simple | Adv]} Bento {@code 12 × 12} touchscreen configuration screen ({@code 348 × 224 px},
 * GUI Scale 3 safe).
 *
 * <ul>
 *     <li><b>Simple:</b> 4 one-click presets, Style (CRT / HUD Glass), Depth (Back / Mid / Front),
 *         Phosphor Theme, HUD Glass Tint & Opacity, Lock Page to Wire, and Panel Title.</li>
 *     <li><b>Adv:</b> Interactive {@code 144 × 144 px} {@code 12 × 12} drag-rectangle canvas editor,
 *         {@code P1..P4} page tabs, and selected widget property inspector.</li>
 * </ul>
 */
public class WireTouchscreenConfigScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 348;
    private static final int PANEL_H = 224;
    private static final int GRID_PX = 144;
    private static final int CELL_PX = GRID_PX / BentoCanvasLayout.GRID_SIZE; // 12px

    private final WireTouchscreenBlockEntity be;
    private final String advKey;
    private CanvasDocument draft;
    private int editPage = 0;
    private int selectedWidgetId = -1;

    private int left;
    private int top;
    private int gridX;
    private int gridY;

    // Drag-to-place rectangle state in Adv editor
    private boolean draggingNew = false;
    private int dragStartCx = 0;
    private int dragStartCy = 0;
    private int dragCurCx = 0;
    private int dragCurCy = 0;

    private EditBox titleBox;
    private EditBox widgetLabelBox;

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
        int y = top + 34;

        titleBox = new EditBox(font, x0, y, 220, 16, Component.translatable("screen.create_brasswire.touchscreen.label"));
        titleBox.setMaxLength(BentoCanvasLayout.MAX_LABEL_LEN);
        titleBox.setValue(draft.title());
        titleBox.setResponder(v -> draft = draft.withTitle(v));
        addRenderableWidget(titleBox);

        // 4 preset buttons
        int py = y + 32;
        addPresetBtn(x0, py, colW, "screen.create_brasswire.touchscreen.preset_buttons", BentoCanvasLayout::presetFourButtons);
        addPresetBtn(x0 + colW + 8, py, colW, "screen.create_brasswire.touchscreen.preset_radar", BentoCanvasLayout::presetRadarAndControls);
        addPresetBtn(x0, py + 22, colW, "screen.create_brasswire.touchscreen.preset_telemetry", BentoCanvasLayout::presetTelemetryConsole);
        addPresetBtn(x0 + colW + 8, py + 22, colW, "screen.create_brasswire.touchscreen.preset_terminal", BentoCanvasLayout::presetCompanionTerminal);

        int sy = py + 54;
        addRenderableWidget(Button.builder(
                Component.literal("Style: " + draft.style().displayName()),
                btn -> { draft = draft.withStyle(draft.style().next()); init(); }
        ).bounds(x0, sy, colW, 18).build());

        addRenderableWidget(Button.builder(
                Component.literal("Depth: " + draft.depth().displayName()),
                btn -> { draft = draft.withDepth(draft.depth().next()); init(); }
        ).bounds(x0 + colW + 8, sy, colW, 18).build());

        addRenderableWidget(Button.builder(
                Component.literal("Theme: " + draft.theme().displayName()),
                btn -> {
                    WireScreenLayout.PhosphorTheme[] themes = WireScreenLayout.PhosphorTheme.values();
                    WireScreenLayout.PhosphorTheme next = themes[(draft.theme().ordinal() + 1) % themes.length];
                    draft = draft.withTheme(next);
                    init();
                }
        ).bounds(x0, sy + 22, colW, 18).build());

        addRenderableWidget(Button.builder(
                Component.literal("Lock Page: " + (draft.lockPageToWire() ? "ON" : "OFF")),
                btn -> { draft = draft.withLockPageToWire(!draft.lockPageToWire()); init(); }
        ).bounds(x0 + colW + 8, sy + 22, colW, 18).build());

        if (draft.style() == PanelStyle.HUD_GLASS) {
            addRenderableWidget(Button.builder(
                    Component.literal(String.format("Tint: #%06X", draft.glassTintRgb())),
                    btn -> {
                        int[] presets = BentoCanvasLayout.TINT_PRESETS;
                        int idx = 0;
                        for (int i = 0; i < presets.length; i++) {
                            if (presets[i] == draft.glassTintRgb()) { idx = (i + 1) % presets.length; break; }
                        }
                        draft = draft.withTint(presets[idx], draft.glassOpacityPct());
                        init();
                    }
            ).bounds(x0, sy + 46, colW, 18).build());

            addRenderableWidget(Button.builder(
                    Component.literal("Opacity: " + draft.glassOpacityPct() + "%"),
                    btn -> {
                        int nextOp = draft.glassOpacityPct() + 10;
                        if (nextOp > BentoCanvasLayout.MAX_GLASS_OPACITY_PCT) nextOp = 5;
                        draft = draft.withTint(draft.glassTintRgb(), nextOp);
                        init();
                    }
            ).bounds(x0 + colW + 8, sy + 46, colW, 18).build());
        }
    }

    private void addPresetBtn(int x, int y, int w, String key, java.util.function.Supplier<CanvasDocument> factory) {
        addRenderableWidget(Button.builder(
                Component.translatable(key),
                btn -> {
                    CanvasDocument preset = factory.get();
                    draft = preset
                            .withStyle(draft.style())
                            .withDepth(draft.depth())
                            .withTint(draft.glassTintRgb(), draft.glassOpacityPct())
                            .withLockPageToWire(draft.lockPageToWire());
                    selectedWidgetId = -1;
                    init();
                }
        ).bounds(x, y, w, 18).build());
    }

    private void initAdvancedMode() {
        // Page tabs P1..P4 above the 12x12 editor
        for (int p = 0; p < BentoCanvasLayout.MAX_PAGES; p++) {
            final int pageIdx = p;
            Button tab = Button.builder(
                    Component.literal((editPage == p ? "[" : "") + "P" + (p + 1) + (editPage == p ? "]" : "")),
                    btn -> { editPage = pageIdx; selectedWidgetId = -1; init(); }
            ).bounds(gridX + p * 36, top + 20, 34, 16).build();
            addRenderableWidget(tab);
        }

        int ix = gridX + GRID_PX + 12;
        int iw = PANEL_W - (ix - left) - 10;
        int iy = top + 24;

        BentoWidget sel = draft.page(editPage).findById(selectedWidgetId);
        if (sel == null) {
            return;
        }

        widgetLabelBox = new EditBox(font, ix, iy + 12, iw, 16, Component.literal("Label"));
        widgetLabelBox.setMaxLength(BentoCanvasLayout.MAX_LABEL_LEN);
        widgetLabelBox.setValue(sel.label());
        widgetLabelBox.setResponder(v -> updateSelected(new BentoWidget(
                sel.id(), sel.kind(), sel.x(), sel.y(), sel.w(), sel.h(),
                v, sel.channel(), sel.action(), sel.targetPage(),
                sel.minValue(), sel.maxValue(), sel.accentRgb()
        )));
        addRenderableWidget(widgetLabelBox);

        addRenderableWidget(Button.builder(
                Component.literal("Type: " + sel.kind().displayName()),
                btn -> {
                    updateSelected(new BentoWidget(
                            sel.id(), sel.kind().next(), sel.x(), sel.y(), sel.w(), sel.h(),
                            sel.label(), sel.channel(), sel.action(), sel.targetPage(),
                            sel.minValue(), sel.maxValue(), sel.accentRgb()
                    ));
                    init();
                }
        ).bounds(ix, iy + 34, iw, 18).build());

        addRenderableWidget(Button.builder(
                Component.literal("Channel: " + sel.channel()),
                btn -> {
                    int nextCh = (sel.channel() % BentoCanvasLayout.MAX_CHANNELS) + 1;
                    updateSelected(new BentoWidget(
                            sel.id(), sel.kind(), sel.x(), sel.y(), sel.w(), sel.h(),
                            sel.label(), nextCh, sel.action(), sel.targetPage(),
                            sel.minValue(), sel.maxValue(), sel.accentRgb()
                    ));
                    init();
                }
        ).bounds(ix, iy + 56, iw, 18).build());

        if (sel.kind() == WidgetKind.BUTTON) {
            addRenderableWidget(Button.builder(
                    Component.literal("Action: " + sel.action().displayName()),
                    btn -> {
                        updateSelected(new BentoWidget(
                                sel.id(), sel.kind(), sel.x(), sel.y(), sel.w(), sel.h(),
                                sel.label(), sel.channel(), sel.action().next(), sel.targetPage(),
                                sel.minValue(), sel.maxValue(), sel.accentRgb()
                        ));
                        init();
                    }
            ).bounds(ix, iy + 78, iw, 18).build());

            if (sel.action() == ButtonAction.GO_TO_PAGE) {
                addRenderableWidget(Button.builder(
                        Component.literal("Target Page: P" + (sel.targetPage() + 1)),
                        btn -> {
                            int nextP = (sel.targetPage() + 1) % BentoCanvasLayout.MAX_PAGES;
                            updateSelected(new BentoWidget(
                                    sel.id(), sel.kind(), sel.x(), sel.y(), sel.w(), sel.h(),
                                    sel.label(), sel.channel(), sel.action(), nextP,
                                    sel.minValue(), sel.maxValue(), sel.accentRgb()
                            ));
                            init();
                        }
                ).bounds(ix, iy + 100, iw, 18).build());
            }
        }

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.touchscreen.delete_widget"),
                btn -> {
                    BentoPage updated = BentoCanvasLayout.removeWidget(draft.page(editPage), sel.id());
                    draft = draft.withPage(updated);
                    selectedWidgetId = -1;
                    init();
                }
        ).bounds(ix, iy + 124, iw, 18).build());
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
        graphics.drawString(font, title, left + 10, top + 6, 0xFFFBBF24, false);

        if (!isAdvancedMode(advKey)) {
            graphics.drawString(font,
                    Component.translatable("screen.create_brasswire.touchscreen.label"),
                    left + 12, top + 22, 0xFFCBD5E1, false);
            graphics.drawString(font,
                    Component.translatable("screen.create_brasswire.touchscreen.presets_header"),
                    left + 12, top + 54, 0xFF94A3B8, false);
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
            graphics.fill(x0, y0, x1, y1, sel ? 0xCC1D4ED8 : 0xBB1E293B);
            graphics.renderOutline(x0, y0, Math.max(2, x1 - x0), Math.max(2, y1 - y0), sel ? 0xFFFDE68A : 0xFF38BDF8);
            String txt = w.label().isEmpty() ? w.kind().displayName() : w.label();
            graphics.drawCenteredString(font, txt, (x0 + x1) / 2, (y0 + y1) / 2 - 4, 0xFFF8FAFC);
        }

        if (draggingNew) {
            int rx0 = Math.min(dragStartCx, dragCurCx);
            int ry0 = Math.min(dragStartCy, dragCurCy);
            int rx1 = Math.max(dragStartCx, dragCurCx) + 1;
            int ry1 = Math.max(dragStartCy, dragCurCy) + 1;
            boolean valid = BentoCanvasLayout.canPlaceWidget(page, rx0, ry0, rx1 - rx0, ry1 - ry0, -1);
            int color = valid ? 0x8822C55E : 0x88EF4444;
            graphics.fill(gridX + rx0 * CELL_PX, gridY + ry0 * CELL_PX,
                    gridX + rx1 * CELL_PX, gridY + ry1 * CELL_PX, color);
        }

        int ix = gridX + GRID_PX + 12;
        if (page.findById(selectedWidgetId) == null) {
            graphics.drawString(font,
                    Component.translatable("screen.create_brasswire.touchscreen.drag_hint"),
                    ix, top + 44, 0xFF94A3B8, false);
        } else {
            graphics.drawString(font,
                    Component.translatable("screen.create_brasswire.touchscreen.widget_label"),
                    ix, top + 24, 0xFFCBD5E1, false);
        }

        graphics.drawString(font,
                page.widgets().size() + "/" + BentoCanvasLayout.MAX_WIDGETS_PER_PAGE + " widgets",
                gridX, gridY + GRID_PX + 4, 0xFF94A3B8, false);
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
                selectedWidgetId = w.id();
                init();
                return true;
            }
        }
        draggingNew = true;
        dragStartCx = cx;
        dragStartCy = cy;
        dragCurCx = cx;
        dragCurCy = cy;
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingNew) {
            dragCurCx = BentoCanvasLayout.clampInt((int) ((mouseX - gridX) / CELL_PX), 0, BentoCanvasLayout.GRID_SIZE - 1);
            dragCurCy = BentoCanvasLayout.clampInt((int) ((mouseY - gridY) / CELL_PX), 0, BentoCanvasLayout.GRID_SIZE - 1);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingNew) {
            draggingNew = false;
            int rx0 = Math.min(dragStartCx, dragCurCx);
            int ry0 = Math.min(dragStartCy, dragCurCy);
            int rw = Math.abs(dragCurCx - dragStartCx) + 1;
            int rh = Math.abs(dragCurCy - dragStartCy) + 1;
            BentoPage page = draft.page(editPage);
            if (BentoCanvasLayout.canPlaceWidget(page, rx0, ry0, rw, rh, -1)) {
                int id = BentoCanvasLayout.nextWidgetId(page);
                BentoWidget created = new BentoWidget(
                        id, WidgetKind.BUTTON, rx0, ry0, rw, rh,
                        "Btn " + id, Math.min(id, BentoCanvasLayout.MAX_CHANNELS),
                        ButtonAction.MOMENTARY, 0, 0, 1, draft.theme().primaryRgb()
                );
                draft = draft.withPage(BentoCanvasLayout.upsertWidget(page, created));
                selectedWidgetId = id;
                init();
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }
}
