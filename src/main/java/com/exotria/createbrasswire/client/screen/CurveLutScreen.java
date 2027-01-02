package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.CurveLutSlotModule;
import com.exotria.createbrasswire.core.curve.CurveLutData;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;

/**
 * Interactive draggable 1D transfer-curve editor ({@code 332x218}, strictly {@code <= 228px}
 * for 1280x720 GUI Scale 3) for the Tier 2 {@code Brass Curve / LUT Chip}.
 */
public class CurveLutScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 332;
    private static final int PANEL_H = 218;
    private static final int GRAPH_W = 192;
    private static final int GRAPH_H = 148;

    private final WireGateBlockEntity gateBe;
    private final BlockPos blockPos;
    private final int slot;

    private CurveLutData draft;
    private CurveLutData.Preset activePreset = CurveLutData.Preset.LINEAR;
    private int draggingIndex = -1;

    private int panelLeft;
    private int panelTop;
    private int graphLeft;
    private int graphTop;

    private EditBox inMinBox;
    private EditBox inMaxBox;
    private EditBox outMinBox;
    private EditBox outMaxBox;
    private EditBox labelBox;

    public CurveLutScreen(WireGateBlockEntity gateBe, int slot) {
        super(Component.translatable("screen.create_brasswire.curve_lut"));
        this.gateBe = gateBe;
        this.blockPos = gateBe.getBlockPos();
        this.slot = slot;
        if (gateBe.getSlot(slot).getModule() instanceof CurveLutSlotModule mod) {
            this.draft = mod.getCurve();
        } else {
            this.draft = CurveLutData.createDefault();
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        panelLeft = (width - PANEL_W) / 2;
        panelTop = Math.max(4, (height - PANEL_H) / 2);
        graphLeft = panelLeft + 10;
        graphTop = panelTop + 26;

        int rx = graphLeft + GRAPH_W + 10;
        int rw = PANEL_W - (rx - panelLeft) - 10;

        addRenderableWidget(Button.builder(interpLabel(), btn -> {
            draft = draft.withInterpolation(draft.interpolation().next());
            btn.setMessage(interpLabel());
        }).bounds(rx, panelTop + 26, rw, 18).build());

        addRenderableWidget(Button.builder(presetLabel(), btn -> {
            activePreset = activePreset.next();
            draft = draft.withPreset(activePreset);
            btn.setMessage(presetLabel());
        }).bounds(rx, panelTop + 48, rw, 18).build());

        int halfW = (rw - 4) / 2;
        inMinBox = new EditBox(font, rx, panelTop + 82, halfW, 16, Component.literal("InMin"));
        inMinBox.setMaxLength(10);
        inMinBox.setValue(fmt(draft.inMin()));
        addRenderableWidget(inMinBox);

        inMaxBox = new EditBox(font, rx + halfW + 4, panelTop + 82, halfW, 16, Component.literal("InMax"));
        inMaxBox.setMaxLength(10);
        inMaxBox.setValue(fmt(draft.inMax()));
        addRenderableWidget(inMaxBox);

        outMinBox = new EditBox(font, rx, panelTop + 114, halfW, 16, Component.literal("OutMin"));
        outMinBox.setMaxLength(10);
        outMinBox.setValue(fmt(draft.outMin()));
        addRenderableWidget(outMinBox);

        outMaxBox = new EditBox(font, rx + halfW + 4, panelTop + 114, halfW, 16, Component.literal("OutMax"));
        outMaxBox.setMaxLength(10);
        outMaxBox.setValue(fmt(draft.outMax()));
        addRenderableWidget(outMaxBox);

        String prevLabel = labelBox != null ? labelBox.getValue() : gateBe.getSlot(slot).getLabel();
        labelBox = new EditBox(font, rx, panelTop + 146, rw, 16, Component.literal("Label"));
        labelBox.setMaxLength(40);
        labelBox.setValue(prevLabel);
        addRenderableWidget(labelBox);

        int btnY = panelTop + PANEL_H - 26;
        addRenderableWidget(Button.builder(Component.translatable("screen.create_brasswire.curve_lut.apply"), btn -> applyAndClose())
                .bounds(rx, btnY, halfW, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), btn -> onClose())
                .bounds(rx + halfW + 4, btnY, halfW, 18).build());
    }

    private Component interpLabel() {
        return Component.translatable("screen.create_brasswire.curve_lut.interp", draft.interpolation().label());
    }

    private Component presetLabel() {
        return Component.translatable("screen.create_brasswire.curve_lut.preset", activePreset.label());
    }

    private void applyAndClose() {
        double inMin = parseDoubleOr(inMinBox != null ? inMinBox.getValue() : "", draft.inMin());
        double inMax = parseDoubleOr(inMaxBox != null ? inMaxBox.getValue() : "", draft.inMax());
        double outMin = parseDoubleOr(outMinBox != null ? outMinBox.getValue() : "", draft.outMin());
        double outMax = parseDoubleOr(outMaxBox != null ? outMaxBox.getValue() : "", draft.outMax());
        CurveLutData finalCurve = draft.withRanges(inMin, inMax, outMin, outMax);

        CompoundTag cfg = new CompoundTag();
        cfg.putString("Label", labelBox != null ? labelBox.getValue() : "");
        CurveLutSlotModule.writeCurve(cfg, finalCurve);
        PacketDistributor.sendToServer(new ModuleConfigPayload(blockPos, slot, "curve_lut", cfg));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(graphics, panelLeft, panelTop, PANEL_W, PANEL_H);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        graphics.drawString(font, Component.translatable("screen.create_brasswire.curve_lut_slot", slot + 1),
                panelLeft + 10, panelTop + 6, 0xFFFBBF24, false);
        String ptCount = draft.points().size() + "/" + CurveLutData.MAX_POINTS + " pts";
        graphics.drawString(font, ptCount, graphLeft + GRAPH_W - font.width(ptCount), panelTop + 6, 0xFF94A3B8, false);

        int rx = graphLeft + GRAPH_W + 10;
        graphics.drawString(font, Component.translatable("screen.create_brasswire.curve_lut.in_range"), rx, panelTop + 71, 0xFFCBD5E1, false);
        graphics.drawString(font, Component.translatable("screen.create_brasswire.curve_lut.out_range"), rx, panelTop + 103, 0xFFCBD5E1, false);
        graphics.drawString(font, Component.translatable("screen.create_brasswire.curve_lut.label"), rx, panelTop + 135, 0xFFCBD5E1, false);

        renderGraph(graphics, mouseX, mouseY);

        graphics.drawString(font, Component.translatable("screen.create_brasswire.curve_lut.hint"),
                graphLeft, graphTop + GRAPH_H + 6, 0xFF94A3B8, false);
    }

    private void renderGraph(GuiGraphics graphics, int mouseX, int mouseY) {
        // Dark phosphor backdrop + border
        graphics.fill(graphLeft, graphTop, graphLeft + GRAPH_W, graphTop + GRAPH_H, 0xFF0A1018);
        graphics.renderOutline(graphLeft, graphTop, GRAPH_W, GRAPH_H, 0xFF785A28);

        // 4x4 grid lines
        for (int i = 1; i < 4; i++) {
            int gx = graphLeft + (GRAPH_W * i) / 4;
            int gy = graphTop + (GRAPH_H * i) / 4;
            graphics.fill(gx, graphTop + 1, gx + 1, graphTop + GRAPH_H - 1, 0x33475569);
            graphics.fill(graphLeft + 1, gy, graphLeft + GRAPH_W - 1, gy + 1, 0x33475569);
        }

        // Sample transfer curve densely across graph width
        int prevY = -1;
        for (int px = 0; px < GRAPH_W; px++) {
            double u = px / (double) (GRAPH_W - 1);
            double v = draft.evaluateNormalized(u);
            int sy = graphTop + GRAPH_H - 1 - (int) Math.round(v * (GRAPH_H - 1));
            int sx = graphLeft + px;
            if (prevY >= 0) {
                int y0 = Math.min(prevY, sy);
                int y1 = Math.max(prevY, sy);
                graphics.fill(sx, y0, sx + 1, y1 + 1, 0xFF38BDF8);
            } else {
                graphics.fill(sx, sy, sx + 1, sy + 1, 0xFF38BDF8);
            }
            prevY = sy;
        }

        // Live wired operating point marker
        if (gateBe.getSlot(slot).getModule() instanceof CurveLutSlotModule mod) {
            int lx = graphLeft + (int) Math.round(mod.getLastNormIn() * (GRAPH_W - 1));
            int ly = graphTop + GRAPH_H - 1 - (int) Math.round(mod.getLastNormOut() * (GRAPH_H - 1));
            graphics.fill(lx, graphTop + 1, lx + 1, graphTop + GRAPH_H - 1, 0x4422C55E);
            graphics.fill(lx - 2, ly - 2, lx + 3, ly + 3, 0xFF22C55E);
        }

        // Control-point handles
        List<CurveLutData.Point> pts = draft.points();
        for (int i = 0; i < pts.size(); i++) {
            CurveLutData.Point p = pts.get(i);
            int hx = graphLeft + (int) Math.round(p.x() * (GRAPH_W - 1));
            int hy = graphTop + GRAPH_H - 1 - (int) Math.round(p.y() * (GRAPH_H - 1));
            boolean active = (i == draggingIndex) || (Math.abs(mouseX - hx) <= 5 && Math.abs(mouseY - hy) <= 5);
            int fill = active ? 0xFFFDE047 : 0xFFF59E0B;
            graphics.fill(hx - 3, hy - 3, hx + 4, hy + 4, 0xFF0F172A);
            graphics.fill(hx - 2, hy - 2, hx + 3, hy + 3, fill);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (!isInsideGraph(mouseX, mouseY)) {
            return false;
        }
        int hitIdx = findHandleAt(mouseX, mouseY);
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (hitIdx > 0 && hitIdx < draft.points().size() - 1) {
                draft = draft.withRemovedPoint(hitIdx);
                draggingIndex = -1;
                return true;
            }
            return false;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (hitIdx >= 0) {
                draggingIndex = hitIdx;
                return true;
            }
            // Add a new control point where clicked (if under MAX_POINTS)
            double nx = (mouseX - graphLeft) / (double) (GRAPH_W - 1);
            double ny = 1.0 - (mouseY - graphTop) / (double) (GRAPH_H - 1);
            int before = draft.points().size();
            draft = draft.withAddedPoint(nx, ny);
            if (draft.points().size() > before) {
                draggingIndex = findHandleAt(mouseX, mouseY);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingIndex >= 0 && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            double nx = (mouseX - graphLeft) / (double) (GRAPH_W - 1);
            double ny = 1.0 - (mouseY - graphTop) / (double) (GRAPH_H - 1);
            draft = draft.withMovedPoint(draggingIndex, nx, ny);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && draggingIndex >= 0) {
            draggingIndex = -1;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private boolean isInsideGraph(double mx, double my) {
        return mx >= graphLeft - 4 && mx <= graphLeft + GRAPH_W + 4
                && my >= graphTop - 4 && my <= graphTop + GRAPH_H + 4;
    }

    private int findHandleAt(double mx, double my) {
        List<CurveLutData.Point> pts = draft.points();
        int best = -1;
        double bestDistSq = 49.0; // 7px grab radius
        for (int i = 0; i < pts.size(); i++) {
            double hx = graphLeft + pts.get(i).x() * (GRAPH_W - 1);
            double hy = graphTop + GRAPH_H - 1 - pts.get(i).y() * (GRAPH_H - 1);
            double d2 = (mx - hx) * (mx - hx) + (my - hy) * (my - hy);
            if (d2 <= bestDistSq) {
                bestDistSq = d2;
                best = i;
            }
        }
        return best;
    }

    private static double parseDoubleOr(String text, double fallback) {
        try {
            double v = Double.parseDouble(text.trim());
            return Double.isFinite(v) ? v : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) {
            return Integer.toString((int) Math.rint(v));
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
