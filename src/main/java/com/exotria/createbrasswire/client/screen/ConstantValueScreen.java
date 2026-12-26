package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.io.ConstantValueBlockEntity;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.ConstantConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * 4-slot constant value configuration screen (Number, String, or Vector per slot).
 */
public class ConstantValueScreen extends Screen {

    private final ConstantValueBlockEntity be;
    private final PortType[] slotTypes = new PortType[ConstantValueBlockEntity.SLOT_COUNT];
    private final EditBox[] valueBoxes = new EditBox[ConstantValueBlockEntity.SLOT_COUNT];
    private EditBox labelBox;

    public ConstantValueScreen(ConstantValueBlockEntity be) {
        super(Component.translatable("screen.create_brasswire.constant_value"));
        this.be = be;
        for (int i = 0; i < ConstantValueBlockEntity.SLOT_COUNT; i++) {
            slotTypes[i] = be.getSlot(i).type();
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 280) / 2;
        int top = (height - 180) / 2;

        labelBox = new EditBox(font, left + 56, top + 22, 212, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(be.getCustomLabel());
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
            box.setValue(be.getSlot(i).asString());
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
        PacketDistributor.sendToServer(new ConstantConfigPayload(be.getBlockPos(), values, labelBox.getValue()));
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
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int left = (width - 280) / 2;
        int top = (height - 180) / 2;

        graphics.fill(left, top, left + 280, top + 180, 0xE8161920);
        graphics.renderOutline(left, top, 280, 180, 0xFFD97706);

        graphics.drawString(font, "Constant Value Emitter", left + 10, top + 7, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 26, 0xCBD5E1, false);
        for (int i = 0; i < ConstantValueBlockEntity.SLOT_COUNT; i++) {
            graphics.drawString(font, "Out" + (i + 1), left + 10, top + 52 + i * 24, slotTypes[i].colorRgb(), false);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
