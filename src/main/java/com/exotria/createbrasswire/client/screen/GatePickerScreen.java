package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.core.gate.FormulaEvaluator;
import com.exotria.createbrasswire.core.gate.GateCategory;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.PidControllerMath;
import com.exotria.createbrasswire.core.gate.RichStringFormatter;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.GateConfigPayload;
import com.exotria.createbrasswire.network.PidAutoTunePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Searchable, categorized Gate Picker + scrollable per-port inline constant editor for a specific
 * chip slot on a {@link WireGateBlockEntity}.
 *
 * <p>Includes inline {@code ?} Cheat-Sheet / Help Popover, 1-click example presets, and Live Preview
 * for {@code formula} ("E2-Lite") and {@code format} ({@link RichStringFormatter}) gates, plus a
 * unified {@code [Simple | Adv]} Regulator panel with Responsiveness presets, live error gauge, and
 * Step-Test Auto-Tune for {@code pid_controller}.
 * Uses {@link AbstractBrasswireScreen} for crisp, non-blurred rendering.
 */
public class GatePickerScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 384;
    private static final int PANEL_H = 234;
    private static final int VISIBLE_GATE_ROWS = 7;

    private final WireGateBlockEntity gateBe;
    private final int slot;
    private final String pidAdvMemoryKey;

    private String selectedGateId;
    private GateCategory filterCategory = null; // null = All
    private String searchQuery = "";
    private int scrollOffset = 0;
    private int portScrollOffset = 0;
    private boolean helpOpen = false;
    private PidControllerMath.TuneStatus lastObservedTuneStatus = PidControllerMath.TuneStatus.IDLE;

    private String draftLabel;
    /** Preserves typed constant strings across port scrolling, [Simple | Adv] switches, and ? help toggles. */
    private final Map<String, String> draftConstants = new LinkedHashMap<>();

    private EditBox searchBox;
    private EditBox labelBox;
    private Button pidUseSuggestedBtn;
    private final Map<String, EditBox> visibleConstantBoxes = new LinkedHashMap<>();
    private final List<PortSpec> visibleInputSpecs = new ArrayList<>();
    private final List<Button> gateRowButtons = new ArrayList<>();
    private List<WireGateOp> filteredGates = new ArrayList<>();

    public GatePickerScreen(WireGateBlockEntity gateBe, int slot) {
        super(Component.translatable("screen.create_brasswire.gate_picker"));
        this.gateBe = gateBe;
        this.slot = slot;
        this.pidAdvMemoryKey = blockMemoryKey("pid_gate", gateBe.getBlockPos(), slot);
        WireGateBlockEntity.ChipSlot gs = gateBe.getSlot(slot);
        this.selectedGateId = gs.getGateId();
        this.draftLabel = gs.getLabel();
        this.lastObservedTuneStatus = gs.getPidTuneStatus();
        loadDraftConstantsFromBlock(this.selectedGateId);
    }

    private void loadDraftConstantsFromBlock(String gateId) {
        draftConstants.clear();
        WireGateBlockEntity.ChipSlot gs = gateBe.getSlot(slot);
        WireGateOp op = GateRegistry.get(gateId);
        for (PortSpec spec : op.ports()) {
            if (spec.direction() != PortDirection.INPUT) {
                continue;
            }
            WireValue existing = gs.getConstantOverride(spec.id());
            if (existing != null) {
                draftConstants.put(spec.id(), existing.asString());
            }
        }
    }

    private boolean isFormulaGate() {
        return "formula".equals(selectedGateId);
    }

    private boolean isFormatGate() {
        return "format".equals(selectedGateId);
    }

    private boolean isPidGate() {
        return PidControllerMath.GATE_ID.equals(selectedGateId);
    }

    private boolean isPidAdvanced() {
        return isPidGate() && isAdvancedMode(pidAdvMemoryKey);
    }

    private boolean hasHelpAndPreview() {
        return isFormulaGate() || isFormatGate();
    }

    private int visibleInputRows() {
        return (hasHelpAndPreview() || isPidAdvanced()) ? 4 : 5;
    }

    private double draftNumericOrDefault(String portId, double fallback) {
        String raw = draftConstants.get(portId);
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        try {
            double v = Double.parseDouble(raw.trim());
            return Double.isFinite(v) ? v : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private PidControllerMath.Responsiveness currentPidPreset() {
        double kp = draftNumericOrDefault("Kp", 1.0);
        double ki = draftNumericOrDefault("Ki", 0.0);
        double kd = draftNumericOrDefault("Kd", 0.0);
        return PidControllerMath.Responsiveness.match(kp, ki, kd);
    }

    /**
     * Returns {@code true} if any Advanced PID setting differs from Simple-mode defaults
     * (custom gains, non-zero Deadband or IntegralMax, or non-default OutMin/OutMax).
     */
    private boolean hasNonDefaultPidAdvanced() {
        if (!isPidGate()) {
            return false;
        }
        double kp = draftNumericOrDefault("Kp", 1.0);
        double ki = draftNumericOrDefault("Ki", 0.0);
        double kd = draftNumericOrDefault("Kd", 0.0);
        boolean defaultVanillaGains = Math.abs(kp - 1.0) < 1e-4 && Math.abs(ki) < 1e-4 && Math.abs(kd) < 1e-4;
        boolean matchesPreset = PidControllerMath.Responsiveness.match(kp, ki, kd) != null;
        if (!defaultVanillaGains && !matchesPreset) {
            return true;
        }
        if (Math.abs(draftNumericOrDefault("Deadband", 0.0)) > 1e-6) return true;
        if (Math.abs(draftNumericOrDefault("IntegralMax", 0.0)) > 1e-6) return true;
        if (Math.abs(draftNumericOrDefault("OutMin", -15.0) - (-15.0)) > 1e-4) return true;
        return Math.abs(draftNumericOrDefault("OutMax", 15.0) - 15.0) > 1e-4;
    }

    private List<PortSpec> allInputPorts(WireGateOp op) {
        List<PortSpec> inputs = new ArrayList<>();
        for (PortSpec spec : op.ports()) {
            if (spec.direction() == PortDirection.INPUT) {
                inputs.add(spec);
            }
        }
        return inputs;
    }

    @Override
    protected void init() {
        clearWidgets();
        visibleConstantBoxes.clear();
        visibleInputSpecs.clear();
        gateRowButtons.clear();

        int left = (width - PANEL_W) / 2;
        int top = (height - PANEL_H) / 2;

        // --- Left column: Search, Category, Gate List ---
        searchBox = new EditBox(font, left + 8, top + 20, 150, 16, Component.literal("Search"));
        searchBox.setValue(searchQuery);
        searchBox.setHint(Component.literal("Search gates..."));
        searchBox.setResponder(s -> {
            searchQuery = s;
            scrollOffset = 0;
            refreshGateList();
        });
        addRenderableWidget(searchBox);

        addRenderableWidget(Button.builder(Component.literal("^"), btn -> {
            if (scrollOffset > 0) {
                scrollOffset--;
                refreshGateList();
            }
        }).bounds(left + 162, top + 42, 20, 20).build());

        addRenderableWidget(Button.builder(Component.literal("v"), btn -> {
            if (scrollOffset + VISIBLE_GATE_ROWS < filteredGates.size()) {
                scrollOffset++;
                refreshGateList();
            }
        }).bounds(left + 162, top + 160, 20, 20).build());

        for (int i = 0; i < VISIBLE_GATE_ROWS; i++) {
            int rowIdx = i;
            Button rowBtn = Button.builder(Component.empty(), btn -> {
                int idx = scrollOffset + rowIdx;
                if (idx >= 0 && idx < filteredGates.size()) {
                    String nextId = filteredGates.get(idx).id();
                    if (!nextId.equals(selectedGateId)) {
                        selectedGateId = nextId;
                        portScrollOffset = 0;
                        helpOpen = false;
                        loadDraftConstantsFromBlock(selectedGateId);
                        init();
                    }
                }
            }).bounds(left + 8, top + 42 + i * 20, 150, 18).build();
            gateRowButtons.add(rowBtn);
            addRenderableWidget(rowBtn);
        }

        // --- Right column header: Category filter + optional [?] Help or [Simple | Adv] toggle ---
        String catLabel = filterCategory == null ? "Cat: All" : filterCategory.displayName();
        boolean hasRightHeaderBtn = hasHelpAndPreview() || isPidGate();
        int catW = hasRightHeaderBtn ? 118 : 186;
        addRenderableWidget(Button.builder(Component.literal(catLabel), btn -> {
            GateCategory[] cats = GateCategory.values();
            if (filterCategory == null) {
                filterCategory = cats[0];
            } else if (filterCategory.ordinal() + 1 < cats.length) {
                filterCategory = cats[filterCategory.ordinal() + 1];
            } else {
                filterCategory = null;
            }
            scrollOffset = 0;
            init();
        }).bounds(left + 190, top + 18, catW, 18).build());

        if (hasHelpAndPreview()) {
            String helpLabel = helpOpen ? "Back" : "? Help";
            addRenderableWidget(Button.builder(Component.literal(helpLabel), btn -> {
                helpOpen = !helpOpen;
                init();
            }).bounds(left + 312, top + 18, 64, 18).build());
        } else if (isPidGate()) {
            addSimpleAdvToggle(left + 312, top + 18, 64, 18, pidAdvMemoryKey, hasNonDefaultPidAdvanced(), () -> {
                portScrollOffset = 0;
                init();
            });
        }

        WireGateOp selectedOp = GateRegistry.get(selectedGateId);
        pidUseSuggestedBtn = null;

        if (helpOpen && hasHelpAndPreview()) {
            initHelpPresets(left, top);
        } else if (isPidGate() && !isPidAdvanced()) {
            initPidSimpleWidgets(left, top, selectedOp);
        } else {
            initConfigWidgets(left, top, selectedOp);
            if (isPidAdvanced()) {
                initPidAdvancedFooter(left, top);
            }
        }

        // --- Bottom Apply / Cancel ---
        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 190, top + 210, 90, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 286, top + 210, 90, 18).build());

        refreshGateList();
    }

    @Override
    public void tick() {
        super.tick();
        if (isPidGate()) {
            PidControllerMath.TuneStatus current = gateBe.getSlot(slot).getPidTuneStatus();
            if (current != lastObservedTuneStatus) {
                lastObservedTuneStatus = current;
                if (pidUseSuggestedBtn != null) {
                    pidUseSuggestedBtn.active = (current == PidControllerMath.TuneStatus.READY);
                }
            }
        }
    }

    private void initLabelBox(int left, int top) {
        labelBox = new EditBox(font, left + 228, top + 44, 148, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(draftLabel);
        labelBox.setHint(Component.literal("Optional slot label"));
        labelBox.setResponder(s -> draftLabel = s);
        addRenderableWidget(labelBox);
    }

    private void initPidSimpleWidgets(int left, int top, WireGateOp selectedOp) {
        initLabelBox(left, top);

        // Single clean Setpoint box
        PortSpec setpointSpec = findInput(selectedOp, "Setpoint");
        if (setpointSpec != null) {
            visibleInputSpecs.add(setpointSpec);
            EditBox spBox = new EditBox(font, left + 260, top + 68, 116, 16, Component.literal("Setpoint"));
            spBox.setMaxLength(32);
            String draft = draftConstants.get("Setpoint");
            if (draft != null) {
                spBox.setValue(draft);
            } else {
                spBox.setHint(Component.literal(setpointSpec.defaultValue().formatCompact()));
            }
            spBox.setResponder(val -> {
                if (val == null || val.isEmpty()) {
                    draftConstants.remove("Setpoint");
                } else {
                    draftConstants.put("Setpoint", val);
                }
            });
            visibleConstantBoxes.put("Setpoint", spBox);
            addRenderableWidget(spBox);
        }

        // Responsiveness preset button (Gentle / Balanced / Snappy / Custom)
        PidControllerMath.Responsiveness activePreset = currentPidPreset();
        Component respLabel = activePreset != null
                ? Component.translatable("ui.create_brasswire.pid.responsiveness", activePreset.displayName())
                : Component.translatable("ui.create_brasswire.pid.responsiveness_custom");
        addRenderableWidget(Button.builder(respLabel, btn -> {
            PidControllerMath.Responsiveness next = activePreset == null
                    ? PidControllerMath.Responsiveness.BALANCED
                    : activePreset.next();
            draftConstants.put("Kp", formatTrimDouble(next.kp()));
            draftConstants.put("Ki", formatTrimDouble(next.ki()));
            draftConstants.put("Kd", formatTrimDouble(next.kd()));
            init();
        }).bounds(left + 190, top + 90, 186, 18).build());

        // Auto-Tune Step-Test trigger & 1-click Apply Suggested Gains
        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.pid.auto_tune"), btn -> triggerAutoTuneLive())
                .bounds(left + 194, top + 158, 86, 18).build());

        pidUseSuggestedBtn = Button.builder(Component.translatable("ui.create_brasswire.pid.use_gains"), btn -> applySuggestedPidGains())
                .bounds(left + 284, top + 158, 88, 18).build();
        pidUseSuggestedBtn.active = (gateBe.getSlot(slot).getPidTuneStatus() == PidControllerMath.TuneStatus.READY);
        addRenderableWidget(pidUseSuggestedBtn);
    }

    private void initPidAdvancedFooter(int left, int top) {
        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.pid.auto_tune"), btn -> triggerAutoTuneLive())
                .bounds(left + 194, top + 186, 86, 16).build());

        pidUseSuggestedBtn = Button.builder(Component.translatable("ui.create_brasswire.pid.use_gains"), btn -> applySuggestedPidGains())
                .bounds(left + 284, top + 186, 88, 16).build();
        pidUseSuggestedBtn.active = (gateBe.getSlot(slot).getPidTuneStatus() == PidControllerMath.TuneStatus.READY);
        addRenderableWidget(pidUseSuggestedBtn);
    }

    private void triggerAutoTuneLive() {
        // If the slot isn't saved as pid_controller yet, push current config first without closing so Auto-Tune runs immediately.
        if (!gateBe.getSlot(slot).isPidGate()) {
            sendGateConfigPacket();
        }
        PacketDistributor.sendToServer(new PidAutoTunePayload(gateBe.getBlockPos(), slot));
    }

    private void applySuggestedPidGains() {
        WireGateBlockEntity.ChipSlot gs = gateBe.getSlot(slot);
        if (gs.getPidTuneStatus() != PidControllerMath.TuneStatus.READY) {
            return;
        }
        draftConstants.put("Kp", formatTrimDouble(gs.getPidSuggestedKp()));
        draftConstants.put("Ki", formatTrimDouble(gs.getPidSuggestedKi()));
        draftConstants.put("Kd", formatTrimDouble(gs.getPidSuggestedKd()));
        init();
    }

    private static String formatTrimDouble(double v) {
        if (!Double.isFinite(v)) {
            return "0";
        }
        if (Math.abs(v - Math.rint(v)) < 1e-6) {
            return Long.toString(Math.round(v));
        }
        String s = String.format(Locale.ROOT, "%.3f", v);
        while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private void initConfigWidgets(int left, int top, WireGateOp selectedOp) {
        initLabelBox(left, top);

        List<PortSpec> inputs = allInputPorts(selectedOp);
        int maxVisible = visibleInputRows();
        int maxScroll = Math.max(0, inputs.size() - maxVisible);
        portScrollOffset = Math.max(0, Math.min(portScrollOffset, maxScroll));

        if (inputs.size() > maxVisible) {
            Button upBtn = Button.builder(Component.literal("<"), btn -> {
                if (portScrollOffset > 0) {
                    portScrollOffset--;
                    init();
                }
            }).bounds(left + 338, top + 66, 18, 14).build();
            upBtn.active = portScrollOffset > 0;
            addRenderableWidget(upBtn);

            Button dnBtn = Button.builder(Component.literal(">"), btn -> {
                if (portScrollOffset < maxScroll) {
                    portScrollOffset++;
                    init();
                }
            }).bounds(left + 358, top + 66, 18, 14).build();
            dnBtn.active = portScrollOffset < maxScroll;
            addRenderableWidget(dnBtn);
        }

        int cy = top + 84;
        int end = Math.min(inputs.size(), portScrollOffset + maxVisible);
        for (int i = portScrollOffset; i < end; i++) {
            PortSpec spec = inputs.get(i);
            visibleInputSpecs.add(spec);
            boolean longText = spec.type() == PortType.STRING;
            EditBox box = new EditBox(font, left + 260, cy, 116, 16, Component.literal(spec.displayName()));
            box.setMaxLength(longText ? FormulaEvaluator.MAX_EXPRESSION_LENGTH : 64);
            String draft = draftConstants.get(spec.id());
            if (draft != null) {
                box.setValue(draft);
            } else {
                box.setHint(Component.literal(spec.defaultValue().formatCompact()));
            }
            box.setResponder(val -> {
                if (val == null || val.isEmpty()) {
                    draftConstants.remove(spec.id());
                } else {
                    draftConstants.put(spec.id(), val);
                }
            });
            visibleConstantBoxes.put(spec.id(), box);
            addRenderableWidget(box);
            cy += 20;
        }
    }

    private void initHelpPresets(int left, int top) {
        int py = top + 112;
        if (isFormulaGate()) {
            for (FormulaEvaluator.Preset preset : FormulaEvaluator.PRESETS) {
                String label = trimEllipsis(preset.name() + ": " + preset.expression(), 26);
                addRenderableWidget(Button.builder(Component.literal(label), btn -> {
                    draftConstants.put("Expr", preset.expression());
                    portScrollOffset = 0;
                    helpOpen = false;
                    init();
                }).bounds(left + 194, py, 178, 16).build());
                py += 18;
            }
        } else if (isFormatGate()) {
            for (RichStringFormatter.Preset preset : RichStringFormatter.PRESETS) {
                String label = trimEllipsis(preset.name() + ": " + preset.template(), 26);
                addRenderableWidget(Button.builder(Component.literal(label), btn -> {
                    draftConstants.put("Template", preset.template());
                    portScrollOffset = 0;
                    helpOpen = false;
                    init();
                }).bounds(left + 194, py, 178, 16).build());
                py += 18;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int left = (width - PANEL_W) / 2;
        if (scrollY != 0) {
            int delta = scrollY > 0 ? -1 : 1;
            if (mouseX < left + 186) {
                int max = Math.max(0, filteredGates.size() - VISIBLE_GATE_ROWS);
                int next = Math.max(0, Math.min(max, scrollOffset + delta));
                if (next != scrollOffset) {
                    scrollOffset = next;
                    refreshGateList();
                    return true;
                }
            } else if (!helpOpen && !(isPidGate() && !isPidAdvanced())) {
                WireGateOp op = GateRegistry.get(selectedGateId);
                int max = Math.max(0, allInputPorts(op).size() - visibleInputRows());
                int next = Math.max(0, Math.min(max, portScrollOffset + delta));
                if (next != portScrollOffset) {
                    portScrollOffset = next;
                    init();
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void refreshGateList() {
        filteredGates = new ArrayList<>();
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        for (WireGateOp op : GateRegistry.all()) {
            if (filterCategory != null && op.category() != filterCategory) {
                continue;
            }
            if (!q.isEmpty()
                    && !op.id().toLowerCase(Locale.ROOT).contains(q)
                    && !op.displayName().toLowerCase(Locale.ROOT).contains(q)
                    && !op.description().toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            filteredGates.add(op);
        }
        scrollOffset = Math.max(0, Math.min(scrollOffset, Math.max(0, filteredGates.size() - VISIBLE_GATE_ROWS)));
        for (int i = 0; i < gateRowButtons.size(); i++) {
            Button btn = gateRowButtons.get(i);
            int idx = scrollOffset + i;
            if (idx < filteredGates.size()) {
                WireGateOp op = filteredGates.get(idx);
                boolean sel = op.id().equals(selectedGateId);
                btn.setMessage(Component.literal((sel ? "> " : "") + op.displayName()));
                btn.visible = true;
                btn.active = !sel;
            } else {
                btn.visible = false;
            }
        }
    }

    private void sendGateConfigPacket() {
        WireGateOp op = GateRegistry.get(selectedGateId);
        Map<String, WireValue> constants = new LinkedHashMap<>();
        // Read from draftConstants so scrolled-off ports and [Simple | Adv] hidden ports are always preserved!
        for (Map.Entry<String, String> e : draftConstants.entrySet()) {
            String raw = e.getValue() == null ? "" : e.getValue().trim();
            if (raw.isEmpty()) {
                continue;
            }
            PortSpec spec = findInput(op, e.getKey());
            if (spec == null) {
                continue;
            }
            constants.put(e.getKey(), parseConstant(raw, spec.type()));
        }
        PacketDistributor.sendToServer(new GateConfigPayload(
                gateBe.getBlockPos(),
                slot,
                selectedGateId,
                constants,
                draftLabel == null ? "" : draftLabel
        ));
    }

    private void applyAndClose() {
        sendGateConfigPacket();
        onClose();
    }

    private WireValue resolvePreviewArg(String portId, WireValue fallback) {
        String raw = draftConstants.get(portId);
        if (raw != null && !raw.trim().isEmpty()) {
            return parseConstant(raw.trim(), PortType.ANY);
        }
        return fallback;
    }

    private static PortSpec findInput(WireGateOp op, String id) {
        for (PortSpec p : op.ports()) {
            if (p.direction() == PortDirection.INPUT && p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    private static WireValue parseConstant(String raw, PortType type) {
        return switch (type) {
            case STRING -> WireValue.ofString(raw);
            case VECTOR -> {
                String[] parts = raw.replace("(", "").replace(")", "").split("[,\\s]+");
                double x = parts.length > 0 ? parseDoubleSafe(parts[0]) : 0.0;
                double y = parts.length > 1 ? parseDoubleSafe(parts[1]) : 0.0;
                double z = parts.length > 2 ? parseDoubleSafe(parts[2]) : 0.0;
                yield WireValue.ofVector(x, y, z);
            }
            case ITEM_FILTER -> WireValue.ofItemFilter(MatchSpec.parse(raw));
            case TARGET, LOG_BUFFER -> type.defaultValue();
            case NUMBER, ANY -> {
                if (type == PortType.ANY && raw.startsWith("(") && raw.endsWith(")") && raw.contains(",")) {
                    String[] parts = raw.substring(1, raw.length() - 1).split("[,\\s]+");
                    if (parts.length == 3) {
                        yield WireValue.ofVector(parseDoubleSafe(parts[0]), parseDoubleSafe(parts[1]), parseDoubleSafe(parts[2]));
                    }
                }
                try {
                    yield WireValue.ofNumber(Double.parseDouble(raw));
                } catch (NumberFormatException ignored) {
                    yield type == PortType.ANY ? WireValue.ofString(raw) : WireValue.ZERO;
                }
            }
        };
    }

    private static double parseDoubleSafe(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private static String trimEllipsis(String s, int maxChars) {
        if (s == null || s.length() <= maxChars) {
            return s == null ? "" : s;
        }
        return s.substring(0, Math.max(1, maxChars - 1)) + "~";
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = (height - PANEL_H) / 2;
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);
        // Subtle vertical divider between gate list and configuration pane
        graphics.fill(left + 185, top + 18, left + 186, top + PANEL_H - 8, 0xFF334155);

        if (helpOpen && hasHelpAndPreview()) {
            int hx = left + 190;
            int hy = top + 40;
            graphics.fill(hx, hy, hx + 186, hy + 166, 0xFF0F172A);
            graphics.renderOutline(hx, hy, 186, 166, 0xFFD9A441);
        } else if (isPidGate() && !isPidAdvanced()) {
            int px = left + 190;
            int py = top + 112;
            graphics.fill(px, py, px + 186, py + 70, 0xFF0F172A);
            graphics.renderOutline(px, py, 186, 70, 0xFFD9A441);
        } else if (hasHelpAndPreview() || isPidAdvanced()) {
            int px = left + 190;
            int py = top + 166;
            graphics.fill(px, py, px + 186, py + 40, 0xFF0F172A);
            graphics.renderOutline(px, py, 186, 40, 0xFF475569);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - PANEL_W) / 2;
        int top = (height - PANEL_H) / 2;

        WireGateOp op = GateRegistry.get(selectedGateId);
        graphics.drawString(font, "Wire Gate [#" + (slot + 1) + "]: " + op.displayName(), left + 8, top + 5, 0xFBBF24, false);

        if (helpOpen && hasHelpAndPreview()) {
            renderHelpText(graphics, left, top);
        } else if (isPidGate() && !isPidAdvanced()) {
            renderPidSimpleLabels(graphics, left, top);
        } else {
            renderConfigLabelsAndPreview(graphics, left, top, op);
        }

        graphics.drawWordWrap(font, Component.literal(op.description()), left + 8, top + 188, 174, 0x94A3B8);
    }

    private void renderPidSimpleLabels(GuiGraphics graphics, int left, int top) {
        graphics.drawString(font, "Label:", left + 190, top + 48, 0xCBD5E1, false);

        // Setpoint port label with Brass Number pip
        int numPip = 0xFF000000 | (PortType.NUMBER.colorRgb() & 0xFFFFFF);
        graphics.fill(left + 190, top + 74, left + 194, top + 79, numPip);
        graphics.drawString(font, "Setpoint", left + 198, top + 72, 0xCBD5E1, false);

        // Live regulator needle gauge + Auto-Tune status inside recessed panel (top + 112..182)
        int px = left + 190;
        int py = top + 112;
        WireGateBlockEntity.ChipSlot gs = gateBe.getSlot(slot);
        double needle = gs.getPidNeedleNormalized();
        boolean saturated = gs.isPidSaturated();

        String stateTxt = saturated
                ? (needle >= 0 ? "SAT +" : "SAT -")
                : (Math.abs(needle) < 0.05 ? "LOCKED" : String.format(Locale.ROOT, "ERR %+.0f%%", needle * 100.0));
        int stateColor = saturated ? 0xEF4444 : (Math.abs(needle) < 0.05 ? 0x34D399 : 0xFBBF24);
        graphics.drawString(font, "Needle:", px + 5, py + 5, 0x94A3B8, false);
        graphics.drawString(font, stateTxt, px + 132, py + 5, stateColor, false);

        // Horizontal diegetic needle bar (x: px+6..px+180, y: py+17..py+25)
        int barL = px + 6;
        int barR = px + 180;
        int barMid = (barL + barR) / 2;
        graphics.fill(barL, py + 17, barR, py + 24, 0xFF1E293B);
        graphics.fill(barMid, py + 15, barMid + 1, py + 26, 0xFF94A3B8); // center target mark
        int pipX = barMid + (int) Math.round(needle * ((barR - barL) * 0.5 - 3));
        graphics.fill(pipX - 2, py + 16, pipX + 3, py + 25, 0xFF000000 | stateColor);

        // Auto-Tune live status line
        PidControllerMath.TuneStatus tune = gs.getPidTuneStatus();
        String tuneLine = switch (tune) {
            case IDLE -> "Auto-Tune: Ready to step-test";
            case TESTING -> "Auto-Tune: Measuring plant...";
            case READY -> String.format(Locale.ROOT, "Sug: P=%.2g I=%.2g D=%.2g",
                    gs.getPidSuggestedKp(), gs.getPidSuggestedKi(), gs.getPidSuggestedKd());
            case NO_RESPONSE -> "Auto-Tune: No plant response";
        };
        int tuneColor = switch (tune) {
            case IDLE -> 0x94A3B8;
            case TESTING -> 0xFBBF24;
            case READY -> 0x34D399;
            case NO_RESPONSE -> 0xEF4444;
        };
        graphics.drawString(font, trimEllipsis(tuneLine, 29), px + 5, py + 32, tuneColor, false);

        graphics.drawString(font, "Use [Adv] for Kp/Ki/Kd & Debug", left + 192, top + 191, 0x64748B, false);
    }

    private void renderConfigLabelsAndPreview(GuiGraphics graphics, int left, int top, WireGateOp op) {
        graphics.drawString(font, "Label:", left + 190, top + 48, 0xCBD5E1, false);

        List<PortSpec> inputs = allInputPorts(op);
        String constTitle = inputs.size() > visibleInputRows()
                ? "Constants (" + (portScrollOffset + 1) + "-" + Math.min(inputs.size(), portScrollOffset + visibleInputRows()) + "/" + inputs.size() + "):"
                : "Inline Constants:";
        graphics.drawString(font, constTitle, left + 190, top + 70, 0xCBD5E1, false);

        int cy = top + 88;
        for (PortSpec spec : visibleInputSpecs) {
            // Color-coded v17 PortType pip next to each input port label
            int pipColor = 0xFF000000 | (spec.type().colorRgb() & 0xFFFFFF);
            graphics.fill(left + 190, cy + 2, left + 194, cy + 7, pipColor);
            graphics.drawString(font, trimEllipsis(spec.id(), 10), left + 198, cy, 0xCBD5E1, false);
            cy += 20;
        }

        if (hasHelpAndPreview()) {
            renderLivePreviewText(graphics, left, top);
        } else if (isPidAdvanced()) {
            renderPidAdvancedFooterText(graphics, left, top);
        }
    }

    private void renderPidAdvancedFooterText(GuiGraphics graphics, int left, int top) {
        int px = left + 190;
        int py = top + 166;
        WireGateBlockEntity.ChipSlot gs = gateBe.getSlot(slot);
        PidControllerMath.TuneStatus tune = gs.getPidTuneStatus();
        String topLine = switch (tune) {
            case TESTING -> "Step-Test running...";
            case READY -> String.format(Locale.ROOT, "Sug P=%.2g I=%.2g D=%.2g",
                    gs.getPidSuggestedKp(), gs.getPidSuggestedKi(), gs.getPidSuggestedKd());
            case NO_RESPONSE -> "Step-Test: No plant response";
            case IDLE -> "Debug: Vec3(SP, PV, Out)";
        };
        int topColor = switch (tune) {
            case TESTING -> 0xFBBF24;
            case READY -> 0x34D399;
            case NO_RESPONSE -> 0xEF4444;
            case IDLE -> 0x34D399;
        };
        graphics.drawString(font, trimEllipsis(topLine, 29), px + 5, py + 5, topColor, false);
    }

    private void renderLivePreviewText(GuiGraphics graphics, int left, int top) {
        int px = left + 190;
        int py = top + 166;

        if (isFormulaGate()) {
            String expr = draftConstants.getOrDefault("Expr", "A + B");
            WireValue a = resolvePreviewArg("A", WireValue.ofNumber(3.0));
            WireValue b = resolvePreviewArg("B", WireValue.ofNumber(4.0));
            WireValue c = resolvePreviewArg("C", WireValue.ofNumber(0.5));
            WireValue d = resolvePreviewArg("D", WireValue.ofNumber(30.0));
            FormulaEvaluator.EvalResult res = FormulaEvaluator.evaluate(expr, a, b, c, d);
            graphics.drawString(font, "Live Preview (A=3 B=4 C=.5):", px + 5, py + 4, 0x94A3B8, false);
            if (res.valid()) {
                graphics.drawString(font, "= " + trimEllipsis(res.value().formatCompact(), 26), px + 5, py + 17, 0x34D399, false);
            } else {
                graphics.drawString(font, "! " + trimEllipsis(res.error(), 26), px + 5, py + 17, 0xEF4444, false);
            }
            graphics.drawString(font, "Click '? Help' for syntax & presets", px + 5, py + 29, 0x64748B, false);
        } else if (isFormatGate()) {
            String tpl = draftConstants.getOrDefault("Template", "{0}");
            WireValue a = resolvePreviewArg("A", WireValue.ofNumber(128.4));
            WireValue b = resolvePreviewArg("B", WireValue.ofNumber(42.0));
            WireValue c = resolvePreviewArg("C", WireValue.ofNumber(0.755));
            WireValue d = resolvePreviewArg("D", WireValue.ofVector(new Vec3d(12.3, 64.0, -5.2)));
            String formatted = RichStringFormatter.format(tpl, a, b, c, d);
            graphics.drawString(font, "Live Preview (sample inputs):", px + 5, py + 4, 0x94A3B8, false);
            graphics.drawString(font, "> " + trimEllipsis(formatted, 26), px + 5, py + 17, 0x22D3EE, false);
            graphics.drawString(font, "Click '? Help' for {0:0.1f} & presets", px + 5, py + 29, 0x64748B, false);
        }
    }

    private void renderHelpText(GuiGraphics graphics, int left, int top) {
        int hx = left + 190;
        int hy = top + 40;

        if (isFormulaGate()) {
            graphics.drawString(font, "Formula Cheat-Sheet:", hx + 5, hy + 5, 0xFBBF24, false);
            graphics.drawString(font, "Vars: A,B,C,D  PI,E,TAU", hx + 5, hy + 18, 0xE2E8F0, false);
            graphics.drawString(font, "Vec: A.x .y .z .len vec()", hx + 5, hy + 29, 0x34D399, false);
            graphics.drawString(font, "Math: abs sqrt sin cos min", hx + 5, hy + 40, 0xCBD5E1, false);
            graphics.drawString(font, "  clamp lerp remap ? :", hx + 5, hy + 51, 0xCBD5E1, false);
            graphics.drawString(font, "1-Click Presets:", hx + 5, hy + 64, 0xFBBF24, false);
        } else {
            graphics.drawString(font, "Format Syntax Guide:", hx + 5, hy + 5, 0xFBBF24, false);
            graphics.drawString(font, "{0}=A {1}=B {2}=C {3}=D", hx + 5, hy + 18, 0xE2E8F0, false);
            graphics.drawString(font, "{0:0.1f} dec  {0:+0.1f} sign", hx + 5, hy + 29, 0x22D3EE, false);
            graphics.drawString(font, "{0:03d} int   {0:0.1%} pct", hx + 5, hy + 40, 0xCBD5E1, false);
            graphics.drawString(font, "{0:04X} hex  {0:vec1} vec", hx + 5, hy + 51, 0xCBD5E1, false);
            graphics.drawString(font, "1-Click Templates:", hx + 5, hy + 64, 0xFBBF24, false);
        }
    }
}
