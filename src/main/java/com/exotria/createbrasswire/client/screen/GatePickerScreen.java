package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.core.gate.GateCategory;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.GateConfigPayload;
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
 * Searchable, categorized Gate Picker + per-port constant override screen for a specific
 * chip slot on a {@link WireGateBlockEntity}. Uses {@link AbstractBrasswireScreen} for crisp,
 * non-blurred rendering.
 */
public class GatePickerScreen extends AbstractBrasswireScreen {

    private static final int VISIBLE_ROWS = 7;

    private final WireGateBlockEntity gateBe;
    private final int slot;

    private String selectedGateId;
    private GateCategory filterCategory = null; // null = All
    private String searchQuery = "";
    private int scrollOffset = 0;

    private EditBox searchBox;
    private EditBox labelBox;
    private final Map<String, EditBox> constantBoxes = new LinkedHashMap<>();
    private final List<Button> gateRowButtons = new ArrayList<>();
    private List<WireGateOp> filteredGates = new ArrayList<>();

    public GatePickerScreen(WireGateBlockEntity gateBe, int slot) {
        super(Component.translatable("screen.create_brasswire.gate_picker"));
        this.gateBe = gateBe;
        this.slot = slot;
        this.selectedGateId = gateBe.getSlot(slot).getGateId();
    }

    @Override
    protected void init() {
        clearWidgets();
        constantBoxes.clear();
        gateRowButtons.clear();

        int left = (width - 364) / 2;
        int top = (height - 232) / 2;

        searchBox = new EditBox(font, left + 8, top + 22, 152, 16, Component.literal("Search"));
        searchBox.setValue(searchQuery);
        searchBox.setResponder(s -> {
            searchQuery = s;
            scrollOffset = 0;
            refreshGateList();
        });
        addRenderableWidget(searchBox);

        String catLabel = filterCategory == null ? "Cat: All" : filterCategory.displayName();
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
        }).bounds(left + 164, top + 20, 88, 20).build());

        addRenderableWidget(Button.builder(Component.literal("^"), btn -> {
            if (scrollOffset > 0) {
                scrollOffset--;
                refreshGateList();
            }
        }).bounds(left + 164, top + 44, 20, 20).build());

        addRenderableWidget(Button.builder(Component.literal("v"), btn -> {
            if (scrollOffset + VISIBLE_ROWS < filteredGates.size()) {
                scrollOffset++;
                refreshGateList();
            }
        }).bounds(left + 164, top + 162, 20, 20).build());

        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int rowIdx = i;
            Button rowBtn = Button.builder(Component.empty(), btn -> {
                int idx = scrollOffset + rowIdx;
                if (idx >= 0 && idx < filteredGates.size()) {
                    selectedGateId = filteredGates.get(idx).id();
                    init();
                }
            }).bounds(left + 8, top + 44 + i * 20, 152, 18).build();
            gateRowButtons.add(rowBtn);
            addRenderableWidget(rowBtn);
        }

        WireGateBlockEntity.ChipSlot gs = gateBe.getSlot(slot);

        labelBox = new EditBox(font, left + 192, top + 56, 162, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(gs.getLabel());
        addRenderableWidget(labelBox);

        WireGateOp selectedOp = GateRegistry.get(selectedGateId);
        int cy = top + 86;
        int shownInputs = 0;
        for (PortSpec spec : selectedOp.ports()) {
            if (spec.direction() != PortDirection.INPUT || shownInputs >= 5) {
                continue;
            }
            EditBox box = new EditBox(font, left + 252, cy, 102, 16, Component.literal(spec.displayName()));
            box.setMaxLength(64);
            WireValue existing = gs.getConstantOverride(spec.id());
            if (existing != null) {
                box.setValue(existing.asString());
            } else {
                box.setHint(Component.literal(spec.defaultValue().formatCompact()));
            }
            constantBoxes.put(spec.id(), box);
            addRenderableWidget(box);
            cy += 20;
            shownInputs++;
        }

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 192, top + 200, 78, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 276, top + 200, 78, 20).build());

        refreshGateList();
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
        scrollOffset = Math.max(0, Math.min(scrollOffset, Math.max(0, filteredGates.size() - VISIBLE_ROWS)));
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

    private void applyAndClose() {
        WireGateOp op = GateRegistry.get(selectedGateId);
        Map<String, WireValue> constants = new LinkedHashMap<>();
        for (Map.Entry<String, EditBox> e : constantBoxes.entrySet()) {
            String raw = e.getValue().getValue().trim();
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
                labelBox.getValue()
        ));
        onClose();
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

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 364) / 2;
        int top = (height - 232) / 2;
        drawBrassPanel(graphics, left, top, 364, 232);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 364) / 2;
        int top = (height - 232) / 2;

        WireGateOp op = GateRegistry.get(selectedGateId);
        graphics.drawString(font, "Wire Gate [#" + (slot + 1) + "]: " + op.displayName(), left + 8, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 192, top + 45, 0xCBD5E1, false);
        graphics.drawString(font, "Const Overrides:", left + 192, top + 75, 0xCBD5E1, false);

        int cy = top + 90;
        for (String portId : constantBoxes.keySet()) {
            graphics.drawString(font, portId, left + 194, cy, 0x94A3B8, false);
            cy += 20;
        }

        graphics.drawWordWrap(font, Component.literal(op.description()), left + 8, top + 190, 178, 0x94A3B8);
    }
}
