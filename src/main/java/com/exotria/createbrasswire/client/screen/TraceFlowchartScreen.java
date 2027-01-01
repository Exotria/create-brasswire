package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.client.ClientTraceState;
import com.exotria.createbrasswire.client.ClientTraceState.LiveEdge;
import com.exotria.createbrasswire.client.ClientTraceState.LiveGraph;
import com.exotria.createbrasswire.client.ClientTraceState.LiveNode;
import com.exotria.createbrasswire.network.TraceSubscribePayload;
import com.exotria.createbrasswire.network.TraceTopologyPayload;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

/**
 * Interactive Live Network Flowchart ({@code Trace / Inspect} mode) displaying a bounded
 * bidirectional subgraph ({@code <= 3} hops upstream/downstream, {@code <= 28} nodes) with
 * left-to-right topological columns, type-colored live value pills, dashed curved feedback
 * back-edges, click-to-recenter navigation, through-walls In-World Ping, and {@code [Simple | Adv]}
 * progressive disclosure.
 */
public class TraceFlowchartScreen extends AbstractBrasswireScreen {

    private static final String ADV_MEMORY_KEY = "trace_flowchart";
    private static final int COL_STRIDE = 148;
    private static final int ROW_STRIDE_SIMPLE = 54;
    private static final int ROW_STRIDE_ADV = 64;
    private static final int NODE_W = 114;
    private static final int NODE_H_SIMPLE = 40;
    private static final int NODE_H_ADV = 52;

    private BlockPos centerPos;
    private int centerSlot;
    private boolean subscribed = false;

    private int lastCenteredRevision = -1;
    private float panX = 0.0f;
    private float panY = 0.0f;
    private boolean dragging = false;
    private double dragStartMouseX;
    private double dragStartMouseY;
    private float dragStartPanX;
    private float dragStartPanY;

    // Layout metrics
    private int panelLeft;
    private int panelTop;
    private int panelW;
    private int panelH;
    private int canvasLeft;
    private int canvasTop;
    private int canvasW;
    private int canvasH;

    private final Map<Integer, int[]> nodeRects = new HashMap<>();
    private net.minecraft.client.gui.components.EditBox forceValueBox;
    private String draftForceValue = "100";

    public TraceFlowchartScreen(BlockPos centerPos, int centerSlot) {
        super(Component.translatable("screen.create_brasswire.trace_flowchart"));
        this.centerPos = centerPos.immutable();
        this.centerSlot = Math.max(0, centerSlot);
    }

    @Override
    protected void init() {
        clearWidgets();
        panelW = Math.min(width - 12, 460);
        panelH = Math.min(height - 12, 260);
        panelLeft = (width - panelW) / 2;
        panelTop = (height - panelH) / 2;

        boolean adv = isAdvancedMode(ADV_MEMORY_KEY);
        canvasLeft = panelLeft + 8;
        canvasTop = panelTop + 22;
        canvasW = panelW - 16;
        canvasH = panelH - (adv ? 50 : 46);

        // Unified [Simple | Adv] toggle
        addSimpleAdvToggle(
                panelLeft + panelW - 164,
                panelTop + 2,
                52,
                14,
                ADV_MEMORY_KEY,
                false,
                () -> {
                    lastCenteredRevision = -1;
                    init();
                }
        );

        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.trace.reset_view"), b -> {
            lastCenteredRevision = -1;
        }).bounds(panelLeft + panelW - 108, panelTop + 2, 56, 14).build());

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(panelLeft + panelW - 48, panelTop + 2, 42, 14).build());

        if (adv) {
            int barY = panelTop + panelH - 22;
            forceValueBox = new net.minecraft.client.gui.components.EditBox(
                    font, panelLeft + panelW - 186, barY, 74, 16,
                    Component.translatable("ui.create_brasswire.trace.force_hint"));
            forceValueBox.setMaxLength(48);
            forceValueBox.setValue(draftForceValue);
            forceValueBox.setResponder(v -> draftForceValue = v == null ? "" : v);
            addRenderableWidget(forceValueBox);

            addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.trace.force_btn"), b -> {
                PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunUtilityPayload(
                        com.exotria.createbrasswire.network.ToolgunUtilityPayload.Action.FORCE_VALUE,
                        centerPos, centerSlot, "", false, draftForceValue));
            }).bounds(panelLeft + panelW - 108, barY, 48, 16).build());

            addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.trace.clear_force_btn"), b -> {
                PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunUtilityPayload(
                        com.exotria.createbrasswire.network.ToolgunUtilityPayload.Action.CLEAR_FORCE_VALUE,
                        centerPos, centerSlot, "", false, ""));
            }).bounds(panelLeft + panelW - 56, barY, 48, 16).build());
        } else {
            forceValueBox = null;
        }

        if (!subscribed) {
            requestTrace(centerPos, centerSlot);
            subscribed = true;
        }
    }

    private void requestTrace(BlockPos pos, int slot) {
        this.centerPos = pos.immutable();
        this.centerSlot = Math.max(0, slot);
        this.lastCenteredRevision = -1;
        PacketDistributor.sendToServer(new TraceSubscribePayload(this.centerPos, this.centerSlot, true));
    }

    @Override
    public void removed() {
        super.removed();
        if (subscribed) {
            subscribed = false;
            PacketDistributor.sendToServer(new TraceSubscribePayload(BlockPos.ZERO, 0, false));
            ClientTraceState.clearGraph();
        }
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(graphics, panelLeft, panelTop, panelW, panelH);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        boolean adv = isAdvancedMode(ADV_MEMORY_KEY);

        LiveGraph graph = ClientTraceState.getGraph();
        String headerTitle = title.getString();
        if (graph != null) {
            headerTitle += " (" + graph.nodes().size() + " nodes, " + graph.edges().size() + " wires)";
        }
        graphics.drawString(font, headerTitle, panelLeft + 8, panelTop + 5, 0xFFFBBF24, false);

        // Canvas backdrop & subtle blueprint grid
        graphics.fill(canvasLeft, canvasTop, canvasLeft + canvasW, canvasTop + canvasH, 0xFF0D1118);
        graphics.renderOutline(canvasLeft - 1, canvasTop - 1, canvasW + 2, canvasH + 2, 0x77A855F7);

        if (graph == null || graph.nodes().isEmpty()) {
            graphics.drawCenteredString(font,
                    Component.translatable("ui.create_brasswire.trace.loading"),
                    canvasLeft + canvasW / 2, canvasTop + canvasH / 2 - 4, 0xFF94A3B8);
            renderFooter(graphics);
            return;
        }

        int nodeH = adv ? NODE_H_ADV : NODE_H_SIMPLE;
        int rowStride = adv ? ROW_STRIDE_ADV : ROW_STRIDE_SIMPLE;

        // Compute per-column row counts so each column centers vertically around the canvas midline
        Map<Integer, Integer> colCounts = new HashMap<>();
        for (LiveNode n : graph.nodes()) {
            colCounts.merge(n.column, 1, Integer::sum);
        }

        if (lastCenteredRevision != graph.revision()) {
            panX = 0.0f;
            panY = 0.0f;
            lastCenteredRevision = graph.revision();
        }

        int originX = canvasLeft + canvasW / 2 + Math.round(panX);
        int originY = canvasTop + canvasH / 2 + Math.round(panY);

        nodeRects.clear();
        for (LiveNode n : graph.nodes()) {
            int countInCol = colCounts.getOrDefault(n.column, 1);
            int totalColH = countInCol * rowStride - (rowStride - nodeH);
            int nx = originX + n.column * COL_STRIDE - NODE_W / 2;
            int ny = originY - totalColH / 2 + n.row * rowStride;
            nodeRects.put(n.index, new int[]{nx, ny, NODE_W, nodeH});
        }

        graphics.enableScissor(canvasLeft, canvasTop, canvasLeft + canvasW, canvasTop + canvasH);

        // Subtle vertical column guides + labels
        for (int col = graph.minColumn(); col <= graph.maxColumn(); col++) {
            int colCenterX = originX + col * COL_STRIDE;
            graphics.fill(colCenterX, canvasTop, colCenterX + 1, canvasTop + canvasH, 0x1A64748B);
            String colLbl = col == 0 ? "CENTER" : (col < 0 ? "UP " + col : "DOWN +" + col);
            graphics.drawCenteredString(font, colLbl, colCenterX, canvasTop + 4,
                    col == 0 ? 0xFFFBBF24 : 0xFF64748B);
        }

        // 1. Draw all edges first (forward curves + dashed curved feedback back-edges underneath)
        drawEdges(graphics, graph, adv);

        // 2. Draw all node cards
        LiveNode hoveredNode = null;
        for (LiveNode n : graph.nodes()) {
            int[] rect = nodeRects.get(n.index);
            if (rect == null) continue;
            boolean isCenter = n.index == graph.centerIndex();
            boolean hovered = mouseX >= canvasLeft && mouseX <= canvasLeft + canvasW
                    && mouseY >= canvasTop && mouseY <= canvasTop + canvasH
                    && mouseX >= rect[0] && mouseX <= rect[0] + rect[2]
                    && mouseY >= rect[1] && mouseY <= rect[1] + rect[3];
            if (hovered) {
                hoveredNode = n;
            }
            drawNodeCard(graphics, n, rect[0], rect[1], rect[2], rect[3], isCenter, hovered, adv);
        }

        graphics.disableScissor();

        // Trigger subtle world-ping preview on hover so closing the flowchart immediately shows where it is
        if (hoveredNode != null) {
            ClientTraceState.ping(hoveredNode.pos, hoveredNode.slot, hoveredNode.label, 3500L);
        }

        renderFooter(graphics);
    }

    private void drawEdges(GuiGraphics graphics, LiveGraph graph, boolean adv) {
        Matrix4f mat = graphics.pose().last().pose();
        VertexConsumer vc = graphics.bufferSource().getBuffer(RenderType.gui());
        long ms = Util.getMillis();

        for (LiveEdge edge : graph.edges()) {
            int[] src = nodeRects.get(edge.sourceIndex);
            int[] dst = nodeRects.get(edge.targetIndex);
            if (src == null || dst == null) continue;

            if (edge.backEdge) {
                // Dashed curved feedback loop arching cleanly underneath both nodes
                float x0 = src[0] + src[2] * 0.5f;
                float y0 = src[1] + src[3];
                float x3 = dst[0] + dst[2] * 0.5f;
                float y3 = dst[1] + dst[3];
                float drop = 26.0f + Math.abs(x0 - x3) * 0.14f;
                float cx1 = x0;
                float cy1 = Math.max(y0, y3) + drop;
                float cx2 = x3;
                float cy2 = Math.max(y0, y3) + drop;
                int pulse = ((ms / 350L) & 1L) == 0L ? 0xFFE11D48 : 0xFFF59E0B;
                drawCubicCurve(vc, mat, x0, y0, cx1, cy1, cx2, cy2, x3, y3, 1.8f, pulse, true);
            } else {
                // Smooth forward S-curve from right edge of source to left edge of destination
                float x0 = src[0] + src[2];
                float y0 = src[1] + src[3] * 0.5f;
                float x3 = dst[0];
                float y3 = dst[1] + dst[3] * 0.5f;
                float dx = Math.max(18.0f, Math.abs(x3 - x0) * 0.45f);
                int argb = 0xEE000000 | edge.colorRgb;
                drawCubicCurve(vc, mat, x0, y0, x0 + dx, y0, x3 - dx, y3, x3, y3, 1.7f, argb, false);
                // Small arrowhead at destination
                drawThickSegment(vc, mat, x3 - 5.0f, y3 - 3.0f, x3, y3, 1.5f, argb);
                drawThickSegment(vc, mat, x3 - 5.0f, y3 + 3.0f, x3, y3, 1.5f, argb);
            }
        }
        graphics.flush();

        // Draw live value pills on edge midpoints
        for (LiveEdge edge : graph.edges()) {
            int[] src = nodeRects.get(edge.sourceIndex);
            int[] dst = nodeRects.get(edge.targetIndex);
            if (src == null || dst == null) continue;

            float mx;
            float my;
            if (edge.backEdge) {
                float x0 = src[0] + src[2] * 0.5f;
                float y0 = src[1] + src[3];
                float x3 = dst[0] + dst[2] * 0.5f;
                float y3 = dst[1] + dst[3];
                float drop = 26.0f + Math.abs(x0 - x3) * 0.14f;
                mx = (x0 + x3) * 0.5f;
                my = Math.max(y0, y3) + drop * 0.72f;
            } else {
                mx = (src[0] + src[2] + dst[0]) * 0.5f;
                my = (src[1] + src[3] * 0.5f + dst[1] + dst[3] * 0.5f) * 0.5f;
            }

            String pill = adv
                    ? edge.sourcePort + "->" + edge.targetPort + ": " + edge.valueText
                    : edge.valueText;
            pill = trimWidth(pill, adv ? 92 : 46);
            int pw = font.width(pill) + 6;
            int px = Math.round(mx) - pw / 2;
            int py = Math.round(my) - 5;
            graphics.fill(px, py, px + pw, py + 10, 0xE010141C);
            graphics.renderOutline(px, py, pw, 10, edge.backEdge ? 0xCCE11D48 : (0xCC000000 | edge.colorRgb));
            graphics.drawString(font, pill, px + 3, py + 1,
                    edge.backEdge ? 0xFFFCA5A5 : (0xFF000000 | edge.colorRgb), false);
        }
    }

    private void drawNodeCard(
            GuiGraphics graphics,
            LiveNode n,
            int x,
            int y,
            int w,
            int h,
            boolean isCenter,
            boolean hovered,
            boolean adv
    ) {
        boolean unloaded = (n.statusMask & TraceTopologyPayload.FLAG_UNLOADED) != 0;
        boolean fault = (n.statusMask & (TraceTopologyPayload.FLAG_CYCLE | TraceTopologyPayload.FLAG_THROTTLED)) != 0;

        int bg;
        if (isCenter) {
            bg = 0xFF282012;
        } else if (unloaded) {
            bg = 0xFF171922;
        } else if (hovered) {
            bg = 0xFF1F2937;
        } else {
            bg = 0xFF151B26;
        }

        int border;
        if (isCenter) {
            border = 0xFFFBBF24;
        } else if (fault) {
            border = 0xFFEF4444;
        } else if (hovered) {
            border = 0xFFA855F7;
        } else if (unloaded) {
            border = 0x8864748B;
        } else {
            border = 0xAA475569;
        }

        graphics.fill(x, y, x + w, y + h, bg);
        graphics.renderOutline(x, y, w, h, border);

        // Header line: Smart Name
        graphics.drawString(font, trimWidth(n.label, w - 8), x + 4, y + 4,
                isCenter ? 0xFFFDE68A : (unloaded ? 0xFF94A3B8 : 0xFFF1F5F9), false);

        // Live primary output value + subtitle
        String valLine = "Val: " + n.primaryValue;
        graphics.drawString(font, trimWidth(valLine, w - 8), x + 4, y + 15,
                unloaded ? 0xFF64748B : 0xFF38BDF8, false);

        if (!n.subtitle.isEmpty()) {
            graphics.drawString(font, trimWidth(n.subtitle, w - 8), x + 4, y + 26, 0xFF94A3B8, false);
        } else if (isCenter) {
            graphics.drawString(font, "Selected Node", x + 4, y + 26, 0xFFD97706, false);
        }

        // Advanced row: Hz + Fault/Override Flags + Coords
        if (adv) {
            StringBuilder advLine = new StringBuilder();
            advLine.append(n.updatesPerSec).append("Hz");
            if ((n.statusMask & TraceTopologyPayload.FLAG_OVERRIDDEN) != 0) advLine.append(" OVR");
            if ((n.statusMask & TraceTopologyPayload.FLAG_CYCLE) != 0) advLine.append(" CYC");
            if ((n.statusMask & TraceTopologyPayload.FLAG_THROTTLED) != 0) advLine.append(" THR");
            if (unloaded) advLine.append(" OFF");
            if ((n.statusMask & TraceTopologyPayload.FLAG_SUBLEVEL) != 0) advLine.append(" SUB");
            advLine.append(" ").append(n.pos.getX()).append(",").append(n.pos.getY()).append(",").append(n.pos.getZ());
            boolean overridden = (n.statusMask & TraceTopologyPayload.FLAG_OVERRIDDEN) != 0;
            graphics.drawString(font, trimWidth(advLine.toString(), w - 8), x + 4, y + 38,
                    fault ? 0xFFF87171 : (overridden ? 0xFFFBBF24 : 0xFFCBD5E1), false);
        }

        // [+N more] truncation badges on boundary nodes
        if (n.truncatedUp > 0) {
            String badge = "+" + n.truncatedUp;
            int bw = font.width(badge) + 4;
            graphics.fill(x - bw - 2, y + 2, x - 2, y + 12, 0xDD1E293B);
            graphics.renderOutline(x - bw - 2, y + 2, bw, 10, 0xAAF59E0B);
            graphics.drawString(font, badge, x - bw, y + 3, 0xFFFBBF24, false);
        }
        if (n.truncatedDown > 0) {
            String badge = "+" + n.truncatedDown;
            int bw = font.width(badge) + 4;
            graphics.fill(x + w + 2, y + 2, x + w + 2 + bw, y + 12, 0xDD1E293B);
            graphics.renderOutline(x + w + 2, y + 2, bw, 10, 0xAAF59E0B);
            graphics.drawString(font, badge, x + w + 4, y + 3, 0xFFFBBF24, false);
        }
    }

    private void renderFooter(GuiGraphics graphics) {
        boolean adv = isAdvancedMode(ADV_MEMORY_KEY);
        int maxFooterW = adv ? Math.max(80, panelW - 204) : (panelW - 16);
        String text = Component.translatable("ui.create_brasswire.trace.footer").getString();
        graphics.drawString(font, trimWidth(text, maxFooterW),
                panelLeft + 8, panelTop + panelH - 17, 0xFF94A3B8, false);
    }

    private static void drawCubicCurve(
            VertexConsumer vc,
            Matrix4f mat,
            float x0, float y0,
            float x1, float y1,
            float x2, float y2,
            float x3, float y3,
            float width,
            int argb,
            boolean dashed
    ) {
        int segs = 14;
        float px = x0;
        float py = y0;
        for (int i = 1; i <= segs; i++) {
            float t = i / (float) segs;
            float u = 1.0f - t;
            float nx = u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3;
            float ny = u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3;
            if (!dashed || (i % 2 == 1)) {
                drawThickSegment(vc, mat, px, py, nx, ny, width, argb);
            }
            px = nx;
            py = ny;
        }
    }

    private static void drawThickSegment(
            VertexConsumer vc,
            Matrix4f mat,
            float x0, float y0,
            float x1, float y1,
            float thickness,
            int argb
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-3f) return;
        float nx = (-dy / len) * (thickness * 0.5f);
        float ny = (dx / len) * (thickness * 0.5f);
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        vc.addVertex(mat, x0 + nx, y0 + ny, 0.0f).setColor(r, g, b, a);
        vc.addVertex(mat, x0 - nx, y0 - ny, 0.0f).setColor(r, g, b, a);
        vc.addVertex(mat, x1 - nx, y1 - ny, 0.0f).setColor(r, g, b, a);
        vc.addVertex(mat, x1 + nx, y1 + ny, 0.0f).setColor(r, g, b, a);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (mouseX < canvasLeft || mouseX > canvasLeft + canvasW
                || mouseY < canvasTop || mouseY > canvasTop + canvasH) {
            return false;
        }

        LiveGraph graph = ClientTraceState.getGraph();
        if (graph != null) {
            for (LiveNode n : graph.nodes()) {
                int[] r = nodeRects.get(n.index);
                if (r != null && mouseX >= r[0] && mouseX <= r[0] + r[2]
                        && mouseY >= r[1] && mouseY <= r[1] + r[3]) {
                    ClientTraceState.ping(n.pos, n.slot, n.label, 5000L);
                    if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && n.index != graph.centerIndex()) {
                        requestTrace(n.pos, n.slot);
                        if (minecraft != null && minecraft.player != null) {
                            minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, 1.3f);
                        }
                        return true;
                    }
                    if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                        if (minecraft != null && minecraft.player != null) {
                            minecraft.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.4f, 1.5f);
                        }
                        return true;
                    }
                }
            }
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            dragging = true;
            dragStartMouseX = mouseX;
            dragStartMouseY = mouseY;
            dragStartPanX = panX;
            dragStartPanY = panY;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging) {
            panX = dragStartPanX + (float) (mouseX - dragStartMouseX);
            panY = dragStartPanY + (float) (mouseY - dragStartMouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private String trimWidth(String text, int maxW) {
        if (text == null || font.width(text) <= maxW) {
            return text == null ? "" : text;
        }
        return font.plainSubstrByWidth(text, Math.max(6, maxW - 7)) + "...";
    }
}
