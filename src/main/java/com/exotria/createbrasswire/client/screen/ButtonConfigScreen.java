package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.network.ButtonConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/**
 * Crisp non-blurred configuration UI for a 3D pushable Wire Button chip slot.
 * Allows configuring Momentary/Toggle mode, pulse duration, On/Off values, button color, and label.
 */
public class ButtonConfigScreen extends AbstractBrasswireScreen {

    private static final int[] PRESET_COLORS = {
            0xE11D48, // Crimson Red
            0x22C55E, // Emerald Green
            0xF59E0B, // Brass Amber
            0x3B82F6, // Cobalt Blue
            0x06B6D4, // Avionics Cyan
            0xA855F7, // Violet
            0xF8FAFC, // Crisp White
            0x64748B  // Gunmetal Slate
    };

    private static final String[] PRESET_NAMES = {
            "R", "G", "A", "B", "C", "P", "W", "S"
    };

    private final WireGateBlockEntity be;
    private final int slot;
    private boolean toggleMode;
    private int selectedColorRgb;

    private EditBox labelBox;
    private EditBox durationBox;
    private EditBox onValBox;
    private EditBox offValBox;
    private EditBox hexColorBox;

    public ButtonConfigScreen(WireGateBlockEntity be, int slot) {
        super(Component.translatable("screen.create_brasswire.wire_button"));
        this.be = be;
        this.slot = slot;
        WireGateBlockEntity.ChipSlot cs = be.getSlot(slot);
        this.toggleMode = cs.isButtonToggle();
        this.selectedColorRgb = cs.getButtonColorRgb();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 316) / 2;
        int top = (height - 220) / 2;
        WireGateBlockEntity.ChipSlot cs = be.getSlot(slot);

        labelBox = new EditBox(font, left + 56, top + 24, 248, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(cs.getLabel());
        labelBox.setHint(Component.literal("Optional label (e.g. LAUNCH, HORN)"));
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(modeLabel(), btn -> {
            toggleMode = !toggleMode;
            btn.setMessage(modeLabel());
        }).bounds(left + 10, top + 46, 146, 18).build());

        durationBox = new EditBox(font, left + 236, top + 47, 68, 16, Component.literal("Ticks"));
        durationBox.setMaxLength(4);
        durationBox.setValue(Integer.toString(cs.getButtonPulseDuration()));
        addRenderableWidget(durationBox);

        onValBox = new EditBox(font, left + 68, top + 74, 82, 16, Component.literal("On"));
        onValBox.setValue(formatClean(cs.getButtonOnValue()));
        addRenderableWidget(onValBox);

        offValBox = new EditBox(font, left + 222, top + 74, 82, 16, Component.literal("Off"));
        offValBox.setValue(formatClean(cs.getButtonOffValue()));
        addRenderableWidget(offValBox);

        // 8 quick color preset swatches
        for (int i = 0; i < PRESET_COLORS.length; i++) {
            final int rgb = PRESET_COLORS[i];
            int bx = left + 10 + i * 24;
            addRenderableWidget(Button.builder(Component.literal(PRESET_NAMES[i]), btn -> {
                selectedColorRgb = rgb;
                if (hexColorBox != null) {
                    hexColorBox.setValue(String.format(Locale.ROOT, "%06X", rgb));
                }
            }).bounds(bx, top + 114, 22, 18).build());
        }

        hexColorBox = new EditBox(font, left + 232, top + 115, 72, 16, Component.literal("Hex"));
        hexColorBox.setMaxLength(7);
        hexColorBox.setValue(String.format(Locale.ROOT, "%06X", selectedColorRgb));
        hexColorBox.setResponder(text -> {
            Integer parsed = parseHexRgb(text);
            if (parsed != null) {
                selectedColorRgb = parsed;
            }
        });
        addRenderableWidget(hexColorBox);

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 66, top + 188, 88, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 162, top + 188, 88, 20).build());
    }

    private Component modeLabel() {
        return Component.literal("Mode: " + (toggleMode ? "Toggle" : "Momentary"));
    }

    private void applyAndClose() {
        int ticks = parseIntOr(durationBox.getValue(), 10);
        double onVal = parseDoubleOr(onValBox.getValue(), 1.0);
        double offVal = parseDoubleOr(offValBox.getValue(), 0.0);
        Integer hexParsed = parseHexRgb(hexColorBox.getValue());
        int rgb = hexParsed != null ? hexParsed : selectedColorRgb;

        PacketDistributor.sendToServer(new ButtonConfigPayload(
                be.getBlockPos(),
                slot,
                toggleMode,
                Math.max(1, Math.min(400, ticks)),
                onVal,
                offVal,
                rgb & 0xFFFFFF,
                labelBox.getValue()
        ));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 316) / 2;
        int top = (height - 220) / 2;
        drawBrassPanel(graphics, left, top, 316, 220);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 316) / 2;
        int top = (height - 220) / 2;

        graphics.drawString(font, "Configure Wire Button [#" + (slot + 1) + "]", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 28, 0xCBD5E1, false);
        graphics.drawString(font, "Pulse (t):", left + 172, top + 51, 0xCBD5E1, false);
        graphics.drawString(font, "On Value:", left + 10, top + 78, 0x4ADE80, false);
        graphics.drawString(font, "Off Value:", left + 162, top + 78, 0x94A3B8, false);

        int dur = Math.max(1, Math.min(400, parseIntOr(durationBox != null ? durationBox.getValue() : "10", 10)));
        String durInfo = toggleMode
                ? "Toggle mode stays ON until clicked again."
                : String.format(Locale.ROOT, "Momentary pulse: %d ticks (%.2f sec)", dur, dur / 20.0);
        graphics.drawString(font, durInfo, left + 10, top + 97, 0x94A3B8, false);

        graphics.drawString(font, "Color (#):", left + 204, top + 119, 0xCBD5E1, false);

        // Color swatch bars underneath preset buttons + large live preview cap
        for (int i = 0; i < PRESET_COLORS.length; i++) {
            int bx = left + 10 + i * 24;
            graphics.fill(bx + 1, top + 134, bx + 21, top + 140, 0xFF000000 | PRESET_COLORS[i]);
        }
        // Live button cap preview swatch
        graphics.fill(left + 10, top + 148, left + 306, top + 166, 0xFF1E293B);
        graphics.fill(left + 14, top + 151, left + 64, top + 163, 0xFF000000 | selectedColorRgb);
        graphics.drawString(font, String.format(Locale.ROOT, "Button Color: #%06X", selectedColorRgb),
                left + 72, top + 153, 0xE2E8F0, false);
        graphics.drawString(font, "Right-click presses button | Shift+Right-click opens this menu.",
                left + 10, top + 172, 0x64748B, false);
    }

    private static int parseIntOr(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static double parseDoubleOr(String s, double fallback) {
        try {
            double v = Double.parseDouble(s.trim());
            return Double.isFinite(v) ? v : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static Integer parseHexRgb(String s) {
        if (s == null) return null;
        String clean = s.trim();
        if (clean.startsWith("#")) clean = clean.substring(1);
        if (clean.startsWith("0x") || clean.startsWith("0X")) clean = clean.substring(2);
        if (clean.length() != 6) return null;
        try {
            return Integer.parseInt(clean, 16) & 0xFFFFFF;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String formatClean(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9) {
            return Long.toString(Math.round(v));
        }
        return Double.toString(v);
    }
}
