package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.SplineTrackSlotModule;
import com.exotria.createbrasswire.core.spline.SplineTrackData;
import com.exotria.createbrasswire.core.spline.SplineTrackMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;

/**
 * Compact {@code 336x218} modal editor (strictly {@code <= 228px} tall for 1280x720 GUI Scale 3)
 * for the Tier 2 {@code Brass Spline / Waypoint Track Chip}.
 */
public class SplineTrackScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 336;
    private static final int PANEL_H = 218;
    private static final int VISIBLE_ROWS = 7;
    private static final int ROW_H = 15;
    private static final double[] TENSION_PRESETS = {0.0, 0.25, 0.5, 0.75, 1.0};
    private static final float[] WIDTH_PRESETS = {0.04f, 0.07f, 0.13f, 0.20f};

    private final WireGateBlockEntity gateBe;
    private final BlockPos blockPos;
    private final int slot;

    private SplineTrackData draft;
    private int selectedIdx = 0;
    private int scrollOffset = 0;

    private int panelLeft;
    private int panelTop;
    private int listLeft;
    private int listTop;
    private int listW = 148;
    private int previewLeft;
    private int previewTop;
    private int previewW = 160;
    private int previewH = 74;

    private EditBox labelBox;

    public SplineTrackScreen(WireGateBlockEntity gateBe, int slot) {
        super(Component.translatable("screen.create_brasswire.spline_track"));
        this.gateBe = gateBe;
        this.blockPos = gateBe.getBlockPos();
        this.slot = slot;
        if (gateBe.getSlot(slot).getModule() instanceof SplineTrackSlotModule mod) {
            this.draft = mod.getData();
        } else {
            this.draft = SplineTrackData.createDefault();
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        panelLeft = (width - PANEL_W) / 2;
        panelTop = Math.max(4, (height - PANEL_H) / 2);
        listLeft = panelLeft + 10;
        listTop = panelTop + 26;
        previewLeft = listLeft + listW + 8;
        previewTop = panelTop + 26;

        // Left-side waypoint manipulation row (under list)
        int btnY = listTop + VISIBLE_ROWS * ROW_H + 6;
        addRenderableWidget(Button.builder(Component.literal("+ Here"), btn -> {
            addPlayerRelativeWaypoint();
        }).bounds(listLeft, btnY, 44, 16).build());

        addRenderableWidget(Button.builder(Component.literal("Up"), btn -> {
            if (selectedIdx > 0 && selectedIdx < draft.waypoints().size()) {
                draft = draft.moveWaypoint(selectedIdx, -1);
                selectedIdx--;
                clampSelection();
            }
        }).bounds(listLeft + 46, btnY, 24, 16).build());

        addRenderableWidget(Button.builder(Component.literal("Dn"), btn -> {
            if (selectedIdx >= 0 && selectedIdx + 1 < draft.waypoints().size()) {
                draft = draft.moveWaypoint(selectedIdx, 1);
                selectedIdx++;
                clampSelection();
            }
        }).bounds(listLeft + 72, btnY, 24, 16).build());

        addRenderableWidget(Button.builder(Component.literal("Del"), btn -> {
            if (selectedIdx >= 0 && selectedIdx < draft.waypoints().size()) {
                draft = draft.removeWaypoint(selectedIdx);
                clampSelection();
            }
        }).bounds(listLeft + 98, btnY, 24, 16).build());

        addRenderableWidget(Button.builder(Component.literal("Clr"), btn -> {
            draft = draft.clearWaypoints();
            clampSelection();
        }).bounds(listLeft + 124, btnY, 24, 16).build());

        // Right-side parameters beneath 2D top-down preview
        int cy = previewTop + previewH + 6;
        int halfW = (previewW - 4) / 2;

        addRenderableWidget(Button.builder(tensionLabel(), btn -> {
            double next = nextTension(draft.tension());
            draft = draft.withParams(next, draft.closedLoop(), draft.showRibbonDefault(),
                    draft.ribbonStyle(), draft.ribbonColorRgb(), draft.ribbonWidth());
            btn.setMessage(tensionLabel());
        }).bounds(previewLeft, cy, halfW, 16).build());

        addRenderableWidget(Button.builder(loopLabel(), btn -> {
            draft = draft.withParams(draft.tension(), !draft.closedLoop(), draft.showRibbonDefault(),
                    draft.ribbonStyle(), draft.ribbonColorRgb(), draft.ribbonWidth());
            btn.setMessage(loopLabel());
        }).bounds(previewLeft + halfW + 4, cy, halfW, 16).build());

        int cy2 = cy + 20;
        addRenderableWidget(Button.builder(ribbonLabel(), btn -> {
            draft = draft.withParams(draft.tension(), draft.closedLoop(), !draft.showRibbonDefault(),
                    draft.ribbonStyle(), draft.ribbonColorRgb(), draft.ribbonWidth());
            btn.setMessage(ribbonLabel());
        }).bounds(previewLeft, cy2, halfW, 16).build());

        addRenderableWidget(Button.builder(styleLabel(), btn -> {
            draft = draft.withParams(draft.tension(), draft.closedLoop(), draft.showRibbonDefault(),
                    draft.ribbonStyle().next(), draft.ribbonColorRgb(), draft.ribbonWidth());
            btn.setMessage(styleLabel());
        }).bounds(previewLeft + halfW + 4, cy2, halfW, 16).build());

        int cy3 = cy2 + 20;
        addRenderableWidget(Button.builder(colorLabel(), btn -> {
            int nextCol = nextColor(draft.ribbonColorRgb());
            draft = draft.withParams(draft.tension(), draft.closedLoop(), draft.showRibbonDefault(),
                    draft.ribbonStyle(), nextCol, draft.ribbonWidth());
            btn.setMessage(colorLabel());
        }).bounds(previewLeft, cy3, halfW, 16).build());

        addRenderableWidget(Button.builder(widthLabel(), btn -> {
            float nextW = nextWidth(draft.ribbonWidth());
            draft = draft.withParams(draft.tension(), draft.closedLoop(), draft.showRibbonDefault(),
                    draft.ribbonStyle(), draft.ribbonColorRgb(), nextW);
            btn.setMessage(widthLabel());
        }).bounds(previewLeft + halfW + 4, cy3, halfW, 16).build());

        // Bottom row: Label + Apply
        int bottomY = panelTop + PANEL_H - 26;
        labelBox = new EditBox(font, listLeft, bottomY, 210, 16, Component.literal("Label"));
        labelBox.setMaxLength(32);
        labelBox.setValue(gateBe.getSlot(slot).getLabel());
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(Component.translatable("screen.create_brasswire.spline_track.apply"), btn -> {
            sendApply();
            onClose();
        }).bounds(listLeft + 216, bottomY - 1, 100, 18).build());
    }

    private void addPlayerRelativeWaypoint() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 local = SableHelper.projectGlobalToLocal(mc.level, blockPos, eye);
        Vec3 center = Vec3.atCenterOf(blockPos);
        Vec3d rel = new Vec3d(
                Math.rint((local.x - center.x) * 4.0) / 4.0,
                Math.rint((local.y - center.y) * 4.0) / 4.0,
                Math.rint((local.z - center.z) * 4.0) / 4.0
        );
        draft = draft.appendWaypoint(rel);
        selectedIdx = Math.max(0, draft.waypoints().size() - 1);
        clampSelection();
    }

    private void clampSelection() {
        int n = draft.waypoints().size();
        if (n == 0) {
            selectedIdx = -1;
            scrollOffset = 0;
            return;
        }
        selectedIdx = Math.max(0, Math.min(n - 1, selectedIdx));
        if (selectedIdx < scrollOffset) {
            scrollOffset = selectedIdx;
        } else if (selectedIdx >= scrollOffset + VISIBLE_ROWS) {
            scrollOffset = selectedIdx - VISIBLE_ROWS + 1;
        }
        int maxScroll = Math.max(0, n - VISIBLE_ROWS);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));
    }

    private void sendApply() {
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Label", labelBox != null ? labelBox.getValue() : "");
        SplineTrackSlotModule.writeData(cfg, draft);
        PacketDistributor.sendToServer(new ModuleConfigPayload(blockPos, slot, "spline_track", cfg));
    }

    private Component tensionLabel() {
        return Component.literal(String.format(Locale.ROOT, "Tens: %.2f", draft.tension()));
    }

    private Component loopLabel() {
        return Component.literal(draft.closedLoop() ? "Loop: Closed" : "Loop: Open");
    }

    private Component ribbonLabel() {
        return Component.literal(draft.showRibbonDefault() ? "Ribbon: ON" : "Ribbon: OFF");
    }

    private Component styleLabel() {
        return Component.literal("Sty: " + draft.ribbonStyle().label());
    }

    private Component colorLabel() {
        int idx = colorPresetIndex(draft.ribbonColorRgb());
        String[] names = {"Cyan", "Amber", "Green", "Coral", "Violet", "Ivory"};
        return Component.literal("Col: " + names[idx % names.length]);
    }

    private Component widthLabel() {
        float w = draft.ribbonWidth();
        String tag = w <= 0.05f ? "Thin" : (w <= 0.09f ? "Med" : (w <= 0.15f ? "Wide" : "Bold"));
        return Component.literal("Width: " + tag);
    }

    private static double nextTension(double cur) {
        for (int i = 0; i < TENSION_PRESETS.length; i++) {
            if (cur < TENSION_PRESETS[i] - 0.01) {
                return TENSION_PRESETS[i];
            }
        }
        return TENSION_PRESETS[0];
    }

    private static int colorPresetIndex(int rgb) {
        for (int i = 0; i < SplineTrackData.COLOR_PRESETS.length; i++) {
            if (SplineTrackData.COLOR_PRESETS[i] == (rgb & 0xFFFFFF)) {
                return i;
            }
        }
        return 0;
    }

    private static int nextColor(int rgb) {
        int idx = (colorPresetIndex(rgb) + 1) % SplineTrackData.COLOR_PRESETS.length;
        return SplineTrackData.COLOR_PRESETS[idx];
    }

    private static float nextWidth(float cur) {
        for (float w : WIDTH_PRESETS) {
            if (cur < w - 0.005f) {
                return w;
            }
        }
        return WIDTH_PRESETS[0];
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0
                && mouseX >= listLeft && mouseX < listLeft + listW
                && mouseY >= listTop && mouseY < listTop + VISIBLE_ROWS * ROW_H) {
            int row = (int) ((mouseY - listTop) / ROW_H);
            int idx = scrollOffset + row;
            if (idx >= 0 && idx < draft.waypoints().size()) {
                selectedIdx = idx;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxScroll = Math.max(0, draft.waypoints().size() - VISIBLE_ROWS);
        if (maxScroll > 0 && mouseX >= listLeft && mouseX < listLeft + listW) {
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset + (scrollY < 0 ? 1 : -1)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected void renderPanelBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(g, panelLeft, panelTop, PANEL_W, PANEL_H);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        Component titleText = Component.translatable("screen.create_brasswire.spline_track_slot", slot + 1);
        g.drawString(font, titleText, panelLeft + 10, panelTop + 9, 0xFFFBBF24, false);

        String countTag = draft.waypoints().size() + "/" + SplineTrackData.MAX_WAYPOINTS + " pts";
        g.drawString(font, countTag, panelLeft + PANEL_W - font.width(countTag) - 10, panelTop + 9, 0xFFB8C4CE, false);

        renderWaypointList(g);
        renderTopDownPreview(g);

        g.drawString(font, Component.translatable("screen.create_brasswire.spline_track.hint"),
                listLeft, panelTop + PANEL_H - 40, 0xFF9EB0BE, false);
    }

    private void renderWaypointList(GuiGraphics g) {
        int listH = VISIBLE_ROWS * ROW_H;
        g.fill(listLeft, listTop, listLeft + listW, listTop + listH, 0xFF13191D);
        g.renderOutline(listLeft, listTop, listW, listH, 0xFF6B5328);

        List<Vec3d> wps = draft.waypoints();
        if (wps.isEmpty()) {
            g.drawString(font, "Link pts or + Here", listLeft + 8, listTop + 44, 0xFF7B8C98, false);
            return;
        }
        for (int r = 0; r < VISIBLE_ROWS; r++) {
            int idx = scrollOffset + r;
            if (idx >= wps.size()) {
                break;
            }
            int ry = listTop + r * ROW_H;
            boolean sel = idx == selectedIdx;
            if (sel) {
                g.fill(listLeft + 1, ry + 1, listLeft + listW - 1, ry + ROW_H - 1, 0xFF28434A);
            }
            Vec3d wp = wps.get(idx);
            String rowTxt = String.format(Locale.ROOT, "P%d: %.1f, %.1f, %.1f", idx, wp.x(), wp.y(), wp.z());
            g.drawString(font, rowTxt, listLeft + 4, ry + 3, sel ? 0xFFFFE599 : 0xFFD4DEE6, false);
        }
    }

    private void renderTopDownPreview(GuiGraphics g) {
        g.fill(previewLeft, previewTop, previewLeft + previewW, previewTop + previewH, 0xFF10181C);
        g.renderOutline(previewLeft, previewTop, previewW, previewH, 0xFF6B5328);

        List<Vec3d> wps = draft.waypoints();
        if (wps.isEmpty()) {
            g.drawString(font, "Top-Down XZ Preview", previewLeft + 26, previewTop + 32, 0xFF5D727E, false);
            return;
        }

        double minX = 0.0, maxX = 0.0, minZ = 0.0, maxZ = 0.0;
        for (Vec3d p : wps) {
            minX = Math.min(minX, p.x());
            maxX = Math.max(maxX, p.x());
            minZ = Math.min(minZ, p.z());
            maxZ = Math.max(maxZ, p.z());
        }
        double span = Math.max(2.0, Math.max(maxX - minX, maxZ - minZ) * 1.25);
        double cx = (minX + maxX) * 0.5;
        double cz = (minZ + maxZ) * 0.5;
        int pad = 10;
        double scale = Math.min(previewW - 2 * pad, previewH - 2 * pad) / span;
        int midX = previewLeft + previewW / 2;
        int midY = previewTop + previewH / 2;

        // Board origin crosshair
        int ox = midX + (int) Math.round((0.0 - cx) * scale);
        int oy = midY + (int) Math.round((0.0 - cz) * scale);
        g.fill(ox - 2, oy, ox + 3, oy + 1, 0xFF7A6338);
        g.fill(ox, oy - 2, ox + 1, oy + 3, 0xFF7A6338);

        // Curve polyline dots
        int ribbonArgb = 0xFF000000 | draft.ribbonColorRgb();
        List<Vec3d> poly = SplineTrackMath.samplePolyline(draft, 8, -1.0, null);
        for (Vec3d p : poly) {
            int px = midX + (int) Math.round((p.x() - cx) * scale);
            int py = midY + (int) Math.round((p.z() - cz) * scale);
            if (px >= previewLeft + 2 && px < previewLeft + previewW - 2
                    && py >= previewTop + 2 && py < previewTop + previewH - 2) {
                g.fill(px, py, px + 2, py + 2, ribbonArgb);
            }
        }

        // Waypoint markers
        for (int i = 0; i < wps.size(); i++) {
            Vec3d p = wps.get(i);
            int px = midX + (int) Math.round((p.x() - cx) * scale);
            int py = midY + (int) Math.round((p.z() - cz) * scale);
            int col = (i == selectedIdx) ? 0xFF66FA9A : 0xFFF2C864;
            g.fill(px - 2, py - 2, px + 2, py + 2, col);
        }

        // Header badge inside preview showing total length
        var sample = SplineTrackMath.evaluate(draft, 0.0, -1.0, null);
        String lenTxt = String.format(Locale.ROOT, "XZ · %.1f blk", sample.totalLength());
        g.drawString(font, lenTxt, previewLeft + 4, previewTop + 3, 0xFF88A4B0, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
