package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.client.hud.LiveInspectState;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.tool.PortPickerModel;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.network.InspectValuesPayload;
import com.exotria.createbrasswire.network.ToolPortSelectPayload;
import com.exotria.createbrasswire.registry.ModDataComponents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Floating Split-Column Port Picker opened on Right-click in {@code Wire} mode for any Brasswire
 * block or 3×3 chip with 4 or more ports.
 *
 * <p>Displays <b>Inputs</b> (left) and <b>Outputs</b> (right) with live values from
 * {@link LiveInspectState}, v17 type-colored badges, per-node {@code [Simple | Adv]} progressive
 * port filtering, and automatic dimming of incompatible outputs while dragging a wire.
 */
public class SplitPortPickerScreen extends AbstractBrasswireScreen {

    private static final int ROW_H = 18;
    private static final int COL_GUTTER = 8;

    private final BlockPos targetPos;
    private final int targetSlot;
    private final double localX;
    private final double localY;
    private final double localZ;
    private final String advMemoryKey;

    private PortPickerModel model = new PortPickerModel(List.of(), List.of(), 0, false, false);
    private String nodeTitle = "";
    private String draggingPortName = "";
    private PortType draggingPortType = null;
    private boolean draggingSourceFirst = false;

    private List<PortPickerModel.AutoMatchPair> autoMatchPairs = List.of();
    private final java.util.Set<String> uncheckedAutoMatchInputs = new java.util.HashSet<>();
    private boolean autoMatchMode = false;

    private int inputScroll = 0;
    private int outputScroll = 0;
    private boolean showAllPorts = false;
    private boolean portBankFiltered = false;

    // Layout coordinates computed in init()
    private int panelLeft;
    private int panelTop;
    private int panelW;
    private int panelH;
    private int colW;
    private int listTop;
    private int visibleRows;
    private int inputColX;
    private int outputColX;

    public SplitPortPickerScreen(BlockPos targetPos, int targetSlot, double localX, double localY, double localZ) {
        super(Component.translatable("screen.create_brasswire.split_port_picker"));
        this.targetPos = targetPos.immutable();
        this.targetSlot = targetSlot;
        this.localX = localX;
        this.localY = localY;
        this.localZ = localZ;
        this.advMemoryKey = nodeAdvMemoryKey(this.targetPos, this.targetSlot);
    }

    @Override
    protected void init() {
        rebuildModel();
        clearWidgets();

        panelW = Math.min(width - 16, 376);
        colW = (panelW - 20 - COL_GUTTER) / 2;
        int maxRowsAvail = Math.max(4, Math.min(8, (height - 110) / ROW_H));
        int neededRows = autoMatchMode
                ? Math.max(1, autoMatchPairs.size())
                : Math.max(1, Math.max(model.inputs().size(), model.outputs().size()));
        visibleRows = Math.max(3, Math.min(maxRowsAvail, neededRows));
        panelH = Math.min(228, 52 + visibleRows * ROW_H + 34);

        panelLeft = (width - panelW) / 2;
        panelTop = Math.max(4, (height - panelH) / 2);
        listTop = panelTop + 50;
        inputColX = panelLeft + 10;
        outputColX = inputColX + colW + COL_GUTTER;

        inputScroll = clampScroll(inputScroll, autoMatchMode ? autoMatchPairs.size() : model.inputs().size());
        outputScroll = clampScroll(outputScroll, model.outputs().size());

        // Keep live inspection subscribed while picker is open
        LiveInspectState.setTarget(targetPos, targetSlot);

        // Unified [Simple | Adv] toggle in top-right header
        addSimpleAdvToggle(
                panelLeft + panelW - 58,
                panelTop + 2,
                52,
                14,
                advMemoryKey,
                model.hasWiredAdvancedPort(),
                this::init
        );

        int btnY = panelTop + panelH - 24;
        int nextX = panelLeft + 10;
        if (autoMatchMode) {
            int checkedCount = countCheckedAutoMatches();
            addRenderableWidget(Button.builder(
                    Component.translatable("ui.create_brasswire.port_picker.link_checked", checkedCount),
                    btn -> sendAutoMatchLinks()
            ).bounds(nextX, btnY, 118, 18).build());
            nextX += 122;
            addRenderableWidget(Button.builder(
                    Component.translatable("ui.create_brasswire.port_picker.back_ports"),
                    btn -> {
                        autoMatchMode = false;
                        init();
                    }
            ).bounds(nextX, btnY, 72, 18).build());
        } else {
            if (model.draggingWire()) {
                addRenderableWidget(Button.builder(
                        Component.translatable("ui.create_brasswire.port_picker.cancel_wire"),
                        btn -> {
                            PacketDistributor.sendToServer(new ToolPortSelectPayload(
                                    BlockPos.ZERO, 0, "", ToolPortSelectPayload.Action.CANCEL_PENDING, 0, 0, 0));
                            onClose();
                        }
                ).bounds(nextX, btnY, 92, 18).build());
                nextX += 96;
            }
            if (model.draggingWire() && !autoMatchPairs.isEmpty()) {
                addRenderableWidget(Button.builder(
                        Component.translatable("ui.create_brasswire.port_picker.auto_match", autoMatchPairs.size()),
                        btn -> {
                            autoMatchMode = true;
                            inputScroll = 0;
                            init();
                        }
                ).bounds(nextX, btnY, 108, 18).build());
                nextX += 112;
            }
            if (portBankFiltered) {
                addRenderableWidget(Button.builder(
                        Component.translatable("ui.create_brasswire.port_picker.show_all"),
                        btn -> {
                            showAllPorts = true;
                            init();
                        }
                ).bounds(nextX, btnY, 78, 18).build());
            }
        }

        addRenderableWidget(Button.builder(
                Component.translatable("gui.done"),
                btn -> onClose()
        ).bounds(panelLeft + panelW - 68, btnY, 58, 18).build());
    }

    private int countCheckedAutoMatches() {
        int count = 0;
        for (PortPickerModel.AutoMatchPair p : autoMatchPairs) {
            if (!uncheckedAutoMatchInputs.contains(p.inputPortId())) {
                count++;
            }
        }
        return count;
    }

    private void sendAutoMatchLinks() {
        java.util.Map<String, String> selected = new java.util.LinkedHashMap<>();
        for (PortPickerModel.AutoMatchPair p : autoMatchPairs) {
            if (!uncheckedAutoMatchInputs.contains(p.inputPortId())) {
                selected.put(p.inputPortId(), p.outputPortId());
            }
        }
        if (selected.isEmpty()) {
            return;
        }
        String encoded = com.exotria.createbrasswire.core.tool.ToolgunSpliceMath.encodeAutoMatchPairs(selected);
        PacketDistributor.sendToServer(new ToolPortSelectPayload(
                targetPos, targetSlot, encoded, ToolPortSelectPayload.Action.AUTO_MATCH_LINK, localX, localY, localZ));
        playClick(1.45f);
        onClose();
    }

    @Override
    public void tick() {
        super.tick();
        LiveInspectState.setTarget(targetPos, targetSlot);
        rebuildModel();
    }

    private void rebuildModel() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        IWireNode endpoint = BrasswireCapabilities.resolveAnySide(mc.level, targetPos, null);
        if (endpoint == null) {
            onClose();
            return;
        }
        WireNode node = endpoint.getNodeForSlot(targetSlot);
        if (node == null) {
            onClose();
            return;
        }
        String rawTitle = endpoint.getInspectTitle(targetSlot);
        this.nodeTitle = (rawTitle == null || rawTitle.isBlank())
                ? mc.level.getBlockState(targetPos).getBlock().getName().getString()
                : rawTitle;

        PendingWireSelection pending = findPendingWire(mc.player);
        this.draggingPortType = null;
        this.draggingPortName = "";
        this.draggingSourceFirst = pending != null && pending.sourceFirst();
        WireNode otherNode = null;
        if (pending != null && mc.level.isLoaded(pending.receiverPos())) {
            IWireNode otherEndpoint = BrasswireCapabilities.resolveAnySide(mc.level, pending.receiverPos(), null);
            if (otherEndpoint != null) {
                otherNode = otherEndpoint.getNodeForSlot(pending.receiverSlot());
                if (otherNode != null) {
                    PortDirection pendingDir = pending.sourceFirst() ? PortDirection.OUTPUT : PortDirection.INPUT;
                    PortSpec spec = otherNode.findPort(pending.inputPortId(), pendingDir);
                    if (spec != null) {
                        this.draggingPortType = spec.type();
                        this.draggingPortName = spec.displayName();
                    }
                }
            }
        }

        WireNode modelNode = node;
        this.portBankFiltered = false;
        String bankLabel = null;
        if (!showAllPorts) {
            List<PortSpec> bankPorts = endpoint.filterPortsForHitLocation(targetSlot, localX, localY, localZ);
            if (bankPorts != null && !bankPorts.isEmpty() && bankPorts.size() < node.getPorts().size()) {
                this.portBankFiltered = true;
                bankLabel = endpoint.getHitPortBankLabel(targetSlot, localX, localY, localZ);
                final WireNode baseNode = node;
                final List<PortSpec> filteredCopy = List.copyOf(bankPorts);
                modelNode = new WireNode() {
                    @Override public List<PortSpec> getPorts() { return filteredCopy; }
                    @Override public com.exotria.createbrasswire.core.value.WireValue getOutputValue(String id) { return baseNode.getOutputValue(id); }
                    @Override public Map<String, com.exotria.createbrasswire.core.port.WireConnection> getInputConnections() { return baseNode.getInputConnections(); }
                    @Override public com.exotria.createbrasswire.core.value.WireValue getCachedInputValue(String id) { return baseNode.getCachedInputValue(id); }
                    @Override public void setCachedInputValue(String id, com.exotria.createbrasswire.core.value.WireValue v) { baseNode.setCachedInputValue(id, v); }
                    @Override public com.exotria.createbrasswire.core.value.WireValue getConstantOverride(String id) { return baseNode.getConstantOverride(id); }
                    @Override public boolean evaluate(com.exotria.createbrasswire.core.port.WireEvaluationContext ctx) { return false; }
                };
            }
        }
        if (bankLabel != null && !bankLabel.isBlank()) {
            this.nodeTitle = Component.translatable("ui.create_brasswire.port_picker.bank_title", this.nodeTitle, bankLabel).getString();
        }

        boolean adv = isAdvancedMode(advMemoryKey);
        this.model = PortPickerModel.build(modelNode, adv, draggingPortType, draggingSourceFirst, true);
        if (otherNode != null && pending != null) {
            WireNode recv = pending.sourceFirst() ? modelNode : otherNode;
            WireNode src = pending.sourceFirst() ? otherNode : modelNode;
            this.autoMatchPairs = PortPickerModel.findAutoMatches(recv, src, adv);
        } else {
            this.autoMatchPairs = List.of();
        }
        if (this.autoMatchPairs.isEmpty()) {
            this.autoMatchMode = false;
        }
        this.inputScroll = clampScroll(this.inputScroll, autoMatchMode ? autoMatchPairs.size() : model.inputs().size());
        this.outputScroll = clampScroll(this.outputScroll, model.outputs().size());
    }

    private int clampScroll(int scroll, int total) {
        int max = Math.max(0, total - visibleRows);
        return Math.max(0, Math.min(max, scroll));
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(graphics, panelLeft, panelTop, panelW, panelH);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        // Title bar
        String titleStr = trim(nodeTitle.isEmpty() ? title.getString() : nodeTitle, panelW - 76);
        graphics.drawString(font, titleStr, panelLeft + 8, panelTop + 5, 0xFFFBBF24, false);

        // Sub-header status banner
        if (autoMatchMode) {
            graphics.drawString(font,
                    Component.translatable("ui.create_brasswire.port_picker.auto_match_hint", countCheckedAutoMatches(), autoMatchPairs.size()),
                    panelLeft + 10, panelTop + 22, 0xFF4ADE80, false);
        } else if (model.draggingWire() && draggingPortType != null) {
            String badge = PortPickerModel.shortTypeBadge(draggingPortType);
            String key = draggingSourceFirst
                    ? "ui.create_brasswire.port_picker.linking_source_status"
                    : "ui.create_brasswire.port_picker.linking_status";
            Component status = Component.translatable(key, draggingPortName, badge);
            graphics.drawString(font, trim(status.getString(), panelW - 20),
                    panelLeft + 10, panelTop + 22, 0xFF000000 | draggingPortType.colorRgb(), false);
        } else {
            graphics.drawString(font,
                    Component.translatable("ui.create_brasswire.port_picker.select_input_status"),
                    panelLeft + 10, panelTop + 22, 0xFFCBD5E1, false);
        }

        int listH = visibleRows * ROW_H;
        if (autoMatchMode) {
            graphics.drawString(font,
                    Component.translatable("ui.create_brasswire.port_picker.auto_match_header", autoMatchPairs.size()),
                    inputColX, panelTop + 37, 0xFFF59E0B, false);
            graphics.enableScissor(panelLeft + 8, listTop, panelLeft + panelW - 8, listTop + listH);
            renderAutoMatchList(graphics, mouseX, mouseY);
            graphics.disableScissor();
            if (autoMatchPairs.size() > visibleRows) {
                String sc = (inputScroll + 1) + "-" + Math.min(autoMatchPairs.size(), inputScroll + visibleRows)
                        + "/" + autoMatchPairs.size();
                graphics.drawString(font, sc, panelLeft + panelW - 10 - font.width(sc), panelTop + 37, 0xFF64748B, false);
            }
            return;
        }

        // Column headers
        int inHeaderColor = (model.draggingWire() && !draggingSourceFirst) ? 0xFF64748B : 0xFFF59E0B;
        int outHeaderColor = (model.draggingWire() && draggingSourceFirst) ? 0xFF64748B : 0xFF4ADE80;
        graphics.drawString(font,
                Component.translatable("ui.create_brasswire.port_picker.inputs_header", model.inputs().size()),
                inputColX, panelTop + 37, inHeaderColor, false);
        graphics.drawString(font,
                Component.translatable("ui.create_brasswire.port_picker.outputs_header", model.outputs().size()),
                outputColX, panelTop + 37, outHeaderColor, false);

        // Live values map from LiveInspectState (if snapshot matches this node)
        Map<String, String> liveInputs = new HashMap<>();
        Map<String, String> liveOutputs = new HashMap<>();
        InspectValuesPayload snap = LiveInspectState.getLatest();
        if (snap != null && snap.pos().equals(targetPos) && snap.slot() == targetSlot) {
            for (InspectValuesPayload.PortLine line : snap.inputs()) {
                liveInputs.put(line.name(), line.valueText());
            }
            for (InspectValuesPayload.PortLine line : snap.outputs()) {
                liveOutputs.put(line.name(), line.valueText());
            }
        }

        // Render left (Inputs) & right (Outputs) columns with scissor clipping
        graphics.enableScissor(panelLeft + 8, listTop, panelLeft + panelW - 8, listTop + listH);
        renderColumn(graphics, model.inputs(), inputColX, inputScroll, mouseX, mouseY, true, liveInputs);
        renderColumn(graphics, model.outputs(), outputColX, outputScroll, mouseX, mouseY, false, liveOutputs);
        graphics.disableScissor();

        // Scroll indicators when a column overflows
        if (model.inputs().size() > visibleRows) {
            String sc = (inputScroll + 1) + "-" + Math.min(model.inputs().size(), inputScroll + visibleRows)
                    + "/" + model.inputs().size();
            graphics.drawString(font, sc, inputColX + colW - font.width(sc), panelTop + 37, 0xFF64748B, false);
        }
        if (model.outputs().size() > visibleRows) {
            String sc = (outputScroll + 1) + "-" + Math.min(model.outputs().size(), outputScroll + visibleRows)
                    + "/" + model.outputs().size();
            graphics.drawString(font, sc, outputColX + colW - font.width(sc), panelTop + 37, 0xFF64748B, false);
        }

        // Footer hint / hidden advanced port count
        int hintY = listTop + listH + 2;
        if (model.hiddenAdvancedCount() > 0) {
            Component hidden = Component.translatable("ui.create_brasswire.port_picker.hidden_adv",
                    model.hiddenAdvancedCount());
            graphics.drawString(font, hidden, panelLeft + 10, hintY, 0xFFD97706, false);
        } else {
            graphics.drawString(font,
                    Component.translatable("ui.create_brasswire.port_picker.footer_hint"),
                    panelLeft + 10, hintY, 0xFF64748B, false);
        }
    }

    private void renderAutoMatchList(GuiGraphics graphics, int mouseX, int mouseY) {
        int fullW = panelW - 20;
        int end = Math.min(autoMatchPairs.size(), inputScroll + visibleRows);
        for (int i = inputScroll; i < end; i++) {
            PortPickerModel.AutoMatchPair pair = autoMatchPairs.get(i);
            int rowY = listTop + (i - inputScroll) * ROW_H;
            boolean checked = !uncheckedAutoMatchInputs.contains(pair.inputPortId());
            boolean hovered = mouseX >= inputColX && mouseX < inputColX + fullW
                    && mouseY >= rowY && mouseY < rowY + ROW_H - 2;
            int bg = hovered ? 0xEE243044 : (checked ? 0xDD1A242E : 0xAA10131A);
            int border = checked ? (0xBB000000 | pair.type().colorRgb()) : 0x55334155;
            graphics.fill(inputColX, rowY, inputColX + fullW, rowY + ROW_H - 2, bg);
            graphics.renderOutline(inputColX, rowY, fullW, ROW_H - 2, border);

            String box = checked ? "[✓]" : "[ ]";
            graphics.drawString(font, box, inputColX + 6, rowY + 4, checked ? 0xFF4ADE80 : 0xFF64748B, false);
            String badge = PortPickerModel.shortTypeBadge(pair.type());
            graphics.drawString(font, badge, inputColX + 28, rowY + 4, 0xFF000000 | pair.type().colorRgb(), false);
            String pairText = pair.outputDisplayName() + "  ->  " + pair.inputDisplayName()
                    + (pair.alreadyWired() ? " (replace)" : "");
            graphics.drawString(font, trim(pairText, fullW - 60), inputColX + 54, rowY + 4,
                    checked ? 0xFFF1F5F9 : 0xFF64748B, false);
        }
    }

    private void renderColumn(
            GuiGraphics graphics,
            List<PortPickerModel.PortEntry> entries,
            int colX,
            int scrollOffset,
            int mouseX,
            int mouseY,
            boolean isInputColumn,
            Map<String, String> liveValues
    ) {
        if (entries.isEmpty()) {
            graphics.drawString(font,
                    Component.translatable("ui.create_brasswire.port_picker.none"),
                    colX + 4, listTop + 5, 0xFF64748B, false);
            return;
        }
        int end = Math.min(entries.size(), scrollOffset + visibleRows);
        for (int i = scrollOffset; i < end; i++) {
            PortPickerModel.PortEntry entry = entries.get(i);
            int rowY = listTop + (i - scrollOffset) * ROW_H;
            boolean hovered = mouseX >= colX && mouseX < colX + colW && mouseY >= rowY && mouseY < rowY + ROW_H - 2;

            PortSpec spec = entry.spec();
            int typeRgb = spec.type().colorRgb();
            boolean dimmed = !entry.compatible()
                    || (model.draggingWire() && ((draggingSourceFirst && !isInputColumn) || (!draggingSourceFirst && isInputColumn)));

            int bg;
            int border;
            if (dimmed) {
                bg = 0xAA10131A;
                border = 0x44334155;
            } else if (entry.selectable() && hovered) {
                bg = 0xEE243044;
                border = 0xFF000000 | (model.draggingWire() ? 0x4ADE80 : typeRgb);
            } else if (entry.selectable()) {
                bg = 0xDD1A202C;
                border = model.draggingWire() ? (0xBB000000 | typeRgb) : 0x88475569;
            } else {
                bg = 0xCC141822;
                border = 0x55334155;
            }

            graphics.fill(colX, rowY, colX + colW, rowY + ROW_H - 2, bg);
            graphics.renderOutline(colX, rowY, colW, ROW_H - 2, border);

            // Left 3px v17 type color strip
            int barColor = dimmed ? 0x55475569 : (0xFF000000 | typeRgb);
            graphics.fill(colX + 1, rowY + 1, colX + 4, rowY + ROW_H - 3, barColor);

            // Compact type badge [NUM]
            String badge = PortPickerModel.shortTypeBadge(spec.type());
            int badgeColor = dimmed ? 0xFF525E70 : (0xFF000000 | typeRgb);
            graphics.drawString(font, badge, colX + 7, rowY + 4, badgeColor, false);

            // Right-aligned live value or mismatch marker
            String valStr = liveValues.getOrDefault(spec.displayName(),
                    liveValues.getOrDefault(spec.id(), ""));
            if (!entry.compatible()) {
                valStr = "×";
            }
            int valW = valStr.isEmpty() ? 0 : font.width(valStr) + 6;
            int valColor = !entry.compatible() ? 0xFF64748B : (dimmed ? 0xFF64748B : 0xFF94A3B8);
            if (!valStr.isEmpty()) {
                graphics.drawString(font, valStr, colX + colW - font.width(valStr) - 4, rowY + 4, valColor, false);
            }

            // Port name (with wired brass dot if input is currently connected)
            int nameX = colX + 29;
            int availNameW = Math.max(24, colW - 33 - valW);
            String prefix = entry.wired() ? "● " : "";
            String nameText = trim(prefix + spec.displayName(), availNameW);
            int nameColor = dimmed ? 0xFF525E70 : (entry.wired() ? 0xFFFDE68A : 0xFFF1F5F9);
            graphics.drawString(font, nameText, nameX, rowY + 4, nameColor, false);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = scrollY > 0 ? -1 : 1;
        if (autoMatchMode && autoMatchPairs.size() > visibleRows) {
            inputScroll = clampScroll(inputScroll + delta, autoMatchPairs.size());
            return true;
        }
        if (mouseX >= inputColX && mouseX < inputColX + colW && model.inputs().size() > visibleRows) {
            inputScroll = clampScroll(inputScroll + delta, model.inputs().size());
            return true;
        }
        if (mouseX >= outputColX && mouseX < outputColX + colW && model.outputs().size() > visibleRows) {
            outputScroll = clampScroll(outputScroll + delta, model.outputs().size());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (mouseY < listTop || mouseY >= listTop + visibleRows * ROW_H) {
            return false;
        }
        int relRow = (int) ((mouseY - listTop) / ROW_H);

        if (autoMatchMode) {
            int fullW = panelW - 20;
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && mouseX >= inputColX && mouseX < inputColX + fullW) {
                int idx = inputScroll + relRow;
                if (idx >= 0 && idx < autoMatchPairs.size()) {
                    String inId = autoMatchPairs.get(idx).inputPortId();
                    if (!uncheckedAutoMatchInputs.remove(inId)) {
                        uncheckedAutoMatchInputs.add(inId);
                    }
                    playClick(1.1f);
                    init();
                    return true;
                }
            }
            return false;
        }

        // Input column click
        if (mouseX >= inputColX && mouseX < inputColX + colW) {
            int idx = inputScroll + relRow;
            if (idx >= 0 && idx < model.inputs().size()) {
                PortPickerModel.PortEntry entry = model.inputs().get(idx);
                if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && entry.wired()) {
                    PacketDistributor.sendToServer(new ToolPortSelectPayload(
                            targetPos, targetSlot, entry.spec().id(),
                            ToolPortSelectPayload.Action.CLEAR_PORT, localX, localY, localZ));
                    playClick(0.85f);
                    return true;
                }
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && entry.selectable()) {
                    ToolPortSelectPayload.Action act = (model.draggingWire() && draggingSourceFirst)
                            ? ToolPortSelectPayload.Action.LINK_STICKY_INPUT
                            : ToolPortSelectPayload.Action.SELECT_INPUT;
                    PacketDistributor.sendToServer(new ToolPortSelectPayload(
                            targetPos, targetSlot, entry.spec().id(), act, localX, localY, localZ));
                    playClick(act == ToolPortSelectPayload.Action.LINK_STICKY_INPUT ? 1.45f : 1.25f);
                    onClose();
                    return true;
                }
            }
            return false;
        }

        // Output column click
        if (mouseX >= outputColX && mouseX < outputColX + colW) {
            int idx = outputScroll + relRow;
            if (idx >= 0 && idx < model.outputs().size()) {
                PortPickerModel.PortEntry entry = model.outputs().get(idx);
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && entry.selectable()) {
                    ToolPortSelectPayload.Action act = model.draggingWire()
                            ? ToolPortSelectPayload.Action.LINK_OUTPUT
                            : ToolPortSelectPayload.Action.SELECT_OUTPUT;
                    PacketDistributor.sendToServer(new ToolPortSelectPayload(
                            targetPos, targetSlot, entry.spec().id(), act, localX, localY, localZ));
                    playClick(act == ToolPortSelectPayload.Action.LINK_OUTPUT ? 1.45f : 1.25f);
                    onClose();
                    return true;
                }
            }
        }
        return false;
    }

    private void playClick(float pitch) {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, pitch);
        }
    }

    private String trim(String text, int maxW) {
        if (font.width(text) <= maxW) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(8, maxW - 8)) + "...";
    }

    private static PendingWireSelection findPendingWire(Player player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof WiringToolItem) {
            return main.get(ModDataComponents.PENDING_WIRE.get());
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof WiringToolItem) {
            return off.get(ModDataComponents.PENDING_WIRE.get());
        }
        return null;
    }
}
