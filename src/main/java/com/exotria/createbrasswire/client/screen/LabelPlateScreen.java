package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.core.port.LabelPlateIcon;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/**
 * Crisp non-blurred configuration UI for a non-wireable 3x3 Chip Label Plate slot.
 * Allows editing custom text, choosing an icon preset, and picking a custom RGB tint.
 */
public class LabelPlateScreen extends AbstractBrasswireScreen {

    private static final int[] PRESET_COLORS = {
            0xD9A441, // Brass
            0xEF4444, // Crimson
            0xF59E0B, // Amber
            0x34D399, // Emerald
            0x22D3EE, // Cyan
            0x3B82F6, // Cobalt
            0xA855F7, // Violet
            0xE2E8F0  // Silver
    };

    private static final String[] PRESET_NAMES = {
            "Br", "R", "A", "G", "C", "B", "V", "S"
    };

    private final WireGateBlockEntity be;
    private final int slot;
    private LabelPlateIcon selectedIcon;
    private int selectedColorRgb;

    private EditBox labelBox;
    private EditBox hexColorBox;

    public LabelPlateScreen(WireGateBlockEntity be, int slot) {
        super(Component.translatable("screen.create_brasswire.label_plate"));
        this.be = be;
        this.slot = slot;
        WireGateBlockEntity.ChipSlot cs = be.getSlot(slot);
        this.selectedIcon = cs.getLabelPlateIcon();
        this.selectedColorRgb = cs.getLabelPlateColorRgb();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 316) / 2;
        int top = (height - 208) / 2;
        WireGateBlockEntity.ChipSlot cs = be.getSlot(slot);

        labelBox = new EditBox(font, left + 56, top + 24, 248, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(cs.getLabel());
        labelBox.setHint(Component.literal("Plate text (e.g. FUEL, ALARM, PITCH)"));
        addRenderableWidget(labelBox);

        // 8 icon presets in a 4x2 grid
        LabelPlateIcon[] icons = LabelPlateIcon.values();
        for (int i = 0; i < icons.length; i++) {
            final LabelPlateIcon icon = icons[i];
            int col = i % 4;
            int row = i / 4;
            int bx = left + 10 + col * 74;
            int by = top + 58 + row * 22;
            Button btn = Button.builder(Component.literal(icon.displayName()), b -> {
                selectedIcon = icon;
                init();
            }).bounds(bx, by, 70, 18).build();
            btn.active = (icon != selectedIcon);
            addRenderableWidget(btn);
        }

        // 8 quick tint swatches + hex input
        for (int i = 0; i < PRESET_COLORS.length; i++) {
            final int rgb = PRESET_COLORS[i];
            int bx = left + 10 + i * 26;
            addRenderableWidget(Button.builder(Component.literal(PRESET_NAMES[i]), btn -> {
                selectedColorRgb = rgb;
                if (hexColorBox != null) {
                    hexColorBox.setValue(String.format(Locale.ROOT, "%06X", rgb));
                }
            }).bounds(bx, top + 122, 24, 18).build());
        }

        hexColorBox = new EditBox(font, left + 226, top + 123, 78, 16, Component.literal("Hex"));
        hexColorBox.setMaxLength(7);
        hexColorBox.setValue(String.format(Locale.ROOT, "%06X", selectedColorRgb));
        hexColorBox.setResponder(text -> {
            int parsed = WireColor.parseStringRgb(text, -1);
            if (parsed >= 0) {
                selectedColorRgb = parsed;
            }
        });
        addRenderableWidget(hexColorBox);

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 66, top + 176, 88, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 162, top + 176, 88, 20).build());
    }

    private void applyAndClose() {
        CompoundTag cfg = new CompoundTag();
        cfg.putString("PlateIcon", selectedIcon.id());
        cfg.putInt("PlateRgb", selectedColorRgb & 0xFFFFFF);
        cfg.putString("Label", labelBox != null ? labelBox.getValue().trim() : "");
        PacketDistributor.sendToServer(new ModuleConfigPayload(
                be.getBlockPos(),
                slot,
                "label_plate",
                cfg
        ));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 316) / 2;
        int top = (height - 208) / 2;
        drawBrassPanel(graphics, left, top, 316, 208);

        graphics.drawString(font, "Label Plate [#" + (slot + 1) + "] — " + selectedIcon.displayName(),
                left + 10, top + 8, 0xFFD9A441, false);
        graphics.drawString(font, "Label:", left + 10, top + 28, 0xFFCBD5E1, false);
        graphics.drawString(font, "Icon:", left + 10, top + 46, 0xFFCBD5E1, false);
        graphics.drawString(font, "Tint:", left + 10, top + 108, 0xFFCBD5E1, false);

        // Live color swatch preview bar
        int previewColor = 0xFF000000 | (selectedColorRgb & 0xFFFFFF);
        graphics.fill(left + 10, top + 148, left + 304, top + 164, 0xFF0F172A);
        graphics.fill(left + 12, top + 150, left + 38, top + 162, previewColor);
        graphics.drawString(font, WireColor.formatHex(selectedColorRgb) + "  (Zero wire ports / 0 TPS cost)",
                left + 46, top + 152, 0xFF94A3B8, false);
    }
}
