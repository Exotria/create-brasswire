package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.io.ConstantValueBlockEntity;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.ConstantConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * 4-output Constant Value chip configuration screen (supports both unified 3x3 circuit slots and legacy blocks).
 */
public class ConstantValueScreen extends AbstractBrasswireScreen {

    private final BlockPos blockPos;
    private final int chipSlot;
    private final String initialLabel;
    private final WireValue[] initialValues = new WireValue[ConstantValueBlockEntity.SLOT_COUNT];
    private final PortType[] slotTypes = new PortType[ConstantValueBlockEntity.SLOT_COUNT];
    private final EditBox[] valueBoxes = new EditBox[ConstantValueBlockEntity.SLOT_COUNT];
    private EditBox labelBox;

    public ConstantValueScreen(WireGateBlockEntity boardBe, int chipSlot) {
        super(Component.translatable("screen.create_brasswire.constant_value"));
        this.blockPos = boardBe.getBlockPos();
        this.chipSlot = chipSlot;
        WireGateBlockEntity.ChipSlot cs = boardBe.getSlot(chipSlot);
        this.initialLabel = cs.getLabel();
        for (int i = 0; i < ConstantValueBlockEntity.SLOT_COUNT; i++) {
            initialValues[i] = cs.getConstantSlot(i);
            slotTypes[i] = initialValues[i].type();
        }
    }

    public ConstantValueScreen(ConstantValueBlockEntity legacyBe) {
        super(Component.translatable("screen.create_brasswire.constant_value"));
        this.blockPos = legacyBe.getBlockPos();
        this.chipSlot = 0;
        this.initialLabel = legacyBe.getCustomLabel();
        for (int i = 0; i < ConstantValueBlockEntity.SLOT_COUNT; i++) {
            initialValues[i] = legacyBe.getSlot(i);
            slotTypes[i] = initialValues[i].type();
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 280) / 2;
        int top = (height - 180) / 2;

        labelBox = new EditBox(font, left + 56, top + 22, 212, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(initialLabel);
        addRenderableWidget(labelBox);

        for (int i = 0; i < ConstantValueBlockEntity.SLOT_COUNT; i++) {
            int idx = i;
            int y = top + 48 + i * 24;
            addRenderableWidget(Button.builder(Component.literal(slotTypes[idx].serializedName()), btn -> {
                slotTypes[idx] = switch (slotTypes[idx]) {
                    case NUMBER -> PortType.STRING;
                    case STRING -> PortType.VECTOR;
                    default -> PortType.NUMBER;
                };
                btn.setMessage(Component.literal(slotTypes[idx].serializedName()));
            }).bounds(left + 44, y - 1, 56, 18).build());

            EditBox box = new EditBox(font, left + 106, y, 162, 16, Component.literal("Out" + (i + 1)));
            box.setMaxLength(256);
            box.setValue(initialValues[i].asString());
            valueBoxes[i] = box;
            addRenderableWidget(box);
        }

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 50, top + 150, 84, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 146, top + 150, 84, 20).build());
    }

    private void applyAndClose() {
        List<WireValue> values = new ArrayList<>(ConstantValueBlockEntity.SLOT_COUNT);
        for (int i = 0; i < ConstantValueBlockEntity.SLOT_COUNT; i++) {
            String raw = valueBoxes[i].getValue().trim();
            WireValue v = switch (slotTypes[i]) {
                case STRING -> WireValue.ofString(raw);
                case VECTOR -> {
                    String[] p = raw.replace("(", "").replace(")", "").split("[,\\s]+");
                    yield WireValue.ofVector(
                            p.length > 0 ? parseDouble(p[0]) : 0.0,
                            p.length > 1 ? parseDouble(p[1]) : 0.0,
                            p.length > 2 ? parseDouble(p[2]) : 0.0
                    );
                }
                default -> WireValue.ofNumber(parseDouble(raw));
            };
            values.add(v);
        }
        PacketDistributor.sendToServer(new ConstantConfigPayload(blockPos, chipSlot, values, labelBox.getValue()));
        onClose();
    }

    private static double parseDouble(String s) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 280) / 2;
        int top = (height - 180) / 2;
        drawBrassPanel(graphics, left, top, 280, 180);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 280) / 2;
        int top = (height - 180) / 2;

        graphics.drawString(font, "Constant Value [#" + (chipSlot + 1) + "]", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 26, 0xCBD5E1, false);
        for (int i = 0; i < ConstantValueBlockEntity.SLOT_COUNT; i++) {
            graphics.drawString(font, "Out" + (i + 1), left + 10, top + 52 + i * 24, slotTypes[i].colorRgb(), false);
        }
    }
}
