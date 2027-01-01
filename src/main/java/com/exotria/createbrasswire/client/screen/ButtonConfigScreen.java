package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.analog.ControlHardwareModifiersNbt;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.core.analog.ControlHardwareModifiers;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/**
 * Crisp non-blurred configuration UI for an illuminated 3D Wire Button chip slot.
 *
 * <p>Uses {@code [Simple | Adv]} progressive disclosure: Simple mode configures Momentary/Toggle,
 * pulse duration, On/Off values, cap color, and label; Advanced mode reveals Flip-Up Safety Guard,
 * Spring-Return, and Keyed Lock hardware modifiers. Sends updates via {@link ModuleConfigPayload}.
 */
public class ButtonConfigScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 316;
    private static final int PANEL_H = 224;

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

    private final net.minecraft.core.BlockPos pos;
    private final int slot;
    private final String advMemoryKey;

    private boolean toggleMode;
    private int selectedColorRgb;
    private String draftLabel;
    private String draftDuration;
    private String draftOnVal;
    private String draftOffVal;
    private String draftHexColor;

    private boolean safetyGuard;
    private boolean springReturn;
    private boolean keyedLock;
    private String draftLockKey;

    private EditBox labelBox;
    private EditBox durationBox;
    private EditBox onValBox;
    private EditBox offValBox;
    private EditBox hexColorBox;
    private EditBox lockKeyBox;

    public ButtonConfigScreen(WireGateBlockEntity be, int slot) {
        super(Component.translatable("screen.create_brasswire.wire_button"));
        this.pos = be.getBlockPos();
        this.slot = slot;
        this.advMemoryKey = blockMemoryKey("btn_cfg", this.pos, slot);
        WireGateBlockEntity.ChipSlot cs = be.getSlot(slot);
        this.toggleMode = cs.isButtonToggle();
        this.selectedColorRgb = cs.getButtonColorRgb();
        this.draftLabel = cs.getLabel();
        this.draftDuration = Integer.toString(cs.getButtonPulseDuration());
        this.draftOnVal = formatClean(cs.getButtonOnValue());
        this.draftOffVal = formatClean(cs.getButtonOffValue());
        this.draftHexColor = String.format(Locale.ROOT, "%06X", this.selectedColorRgb);

        ControlHardwareModifiers mods = cs.getButtonHardwareModifiers();
        this.safetyGuard = mods.safetyGuard();
        this.springReturn = mods.springReturn();
        this.keyedLock = mods.keyedLock();
        this.draftLockKey = mods.lockKey();
    }

    public ButtonConfigScreen(com.exotria.createbrasswire.content.cockpit.CockpitButtonBlockEntity btn) {
        super(Component.translatable("screen.create_brasswire.wire_button"));
        this.pos = btn.getBlockPos();
        this.slot = 0;
        this.advMemoryKey = blockMemoryKey("cockpit_btn_cfg", this.pos, 0);
        this.toggleMode = btn.isToggleMode();
        this.selectedColorRgb = btn.getColorRgb();
        this.draftLabel = btn.getCustomLabel();
        this.draftDuration = Integer.toString(btn.getPulseDurationTicks());
        this.draftOnVal = formatClean(btn.getOnValue());
        this.draftOffVal = formatClean(btn.getOffValue());
        this.draftHexColor = String.format(Locale.ROOT, "%06X", this.selectedColorRgb);

        ControlHardwareModifiers mods = btn.getHardwareModifiers();
        this.safetyGuard = mods.safetyGuard();
        this.springReturn = mods.springReturn();
        this.keyedLock = mods.keyedLock();
        this.draftLockKey = mods.lockKey();
    }

    private void captureDrafts() {
        if (labelBox != null) draftLabel = labelBox.getValue();
        if (durationBox != null) draftDuration = durationBox.getValue();
        if (onValBox != null) draftOnVal = onValBox.getValue();
        if (offValBox != null) draftOffVal = offValBox.getValue();
        if (hexColorBox != null) draftHexColor = hexColorBox.getValue();
        if (lockKeyBox != null) draftLockKey = lockKeyBox.getValue();
    }

    private ControlHardwareModifiers buildModifiers() {
        String key = lockKeyBox != null ? lockKeyBox.getValue() : draftLockKey;
        return new ControlHardwareModifiers(safetyGuard, springReturn, 0, keyedLock, key);
    }

    @Override
    protected void init() {
        clearWidgets();
        labelBox = null;
        durationBox = null;
        onValBox = null;
        offValBox = null;
        hexColorBox = null;
        lockKeyBox = null;

        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        boolean adv = isAdvancedMode(advMemoryKey);

        addSimpleAdvToggle(left + PANEL_W - 72, top + 2, 66, 14, advMemoryKey, !buildModifiers().isDefault(), () -> {
            captureDrafts();
            init();
        });

        if (!adv) {
            initSimpleTab(left, top);
        } else {
            initAdvancedTab(left, top);
        }

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 66, top + 194, 88, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 162, top + 194, 88, 20).build());
    }

    private void initSimpleTab(int left, int top) {
        labelBox = new EditBox(font, left + 56, top + 24, 248, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(draftLabel);
        labelBox.setHint(Component.literal("Optional label (e.g. LAUNCH, HORN)"));
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(modeLabel(), btn -> {
            toggleMode = !toggleMode;
            btn.setMessage(modeLabel());
        }).bounds(left + 10, top + 46, 146, 18).build());

        durationBox = new EditBox(font, left + 236, top + 47, 68, 16, Component.literal("Ticks"));
        durationBox.setMaxLength(4);
        durationBox.setValue(draftDuration);
        addRenderableWidget(durationBox);

        onValBox = new EditBox(font, left + 68, top + 74, 82, 16, Component.literal("On"));
        onValBox.setValue(draftOnVal);
        addRenderableWidget(onValBox);

        offValBox = new EditBox(font, left + 222, top + 74, 82, 16, Component.literal("Off"));
        offValBox.setValue(draftOffVal);
        addRenderableWidget(offValBox);

        for (int i = 0; i < PRESET_COLORS.length; i++) {
            final int rgb = PRESET_COLORS[i];
            int bx = left + 10 + i * 24;
            addRenderableWidget(Button.builder(Component.literal(PRESET_NAMES[i]), btn -> {
                selectedColorRgb = rgb;
                draftHexColor = String.format(Locale.ROOT, "%06X", rgb);
                if (hexColorBox != null) {
                    hexColorBox.setValue(draftHexColor);
                }
            }).bounds(bx, top + 114, 22, 18).build());
        }

        hexColorBox = new EditBox(font, left + 232, top + 115, 72, 16, Component.literal("Hex"));
        hexColorBox.setMaxLength(7);
        hexColorBox.setValue(draftHexColor);
        hexColorBox.setResponder(text -> {
            Integer parsed = parseHexRgb(text);
            if (parsed != null) {
                selectedColorRgb = parsed;
            }
        });
        addRenderableWidget(hexColorBox);
    }

    private void initAdvancedTab(int left, int top) {
        addRenderableWidget(Button.builder(guardLabel(), btn -> {
            captureDrafts();
            safetyGuard = !safetyGuard;
            btn.setMessage(guardLabel());
        }).bounds(left + 10, top + 36, 144, 18).build());

        addRenderableWidget(Button.builder(springLabel(), btn -> {
            captureDrafts();
            springReturn = !springReturn;
            if (springReturn) {
                toggleMode = false;
            }
            btn.setMessage(springLabel());
        }).bounds(left + 162, top + 36, 144, 18).build());

        addRenderableWidget(Button.builder(keyedLabel(), btn -> {
            captureDrafts();
            keyedLock = !keyedLock;
            btn.setMessage(keyedLabel());
        }).bounds(left + 10, top + 62, 296, 18).build());

        lockKeyBox = new EditBox(font, left + 76, top + 90, 230, 16,
                Component.translatable("ui.create_brasswire.hw_mod.lock_key_label"));
        lockKeyBox.setMaxLength(ControlHardwareModifiers.MAX_LOCK_KEY_LEN);
        lockKeyBox.setValue(draftLockKey);
        lockKeyBox.setHint(Component.translatable("ui.create_brasswire.hw_mod.lock_key_hint"));
        addRenderableWidget(lockKeyBox);
    }

    private Component modeLabel() {
        return Component.literal("Mode: " + (toggleMode ? "Toggle" : "Momentary"));
    }

    private Component guardLabel() {
        return Component.translatable(safetyGuard
                ? "ui.create_brasswire.hw_mod.guard_on"
                : "ui.create_brasswire.hw_mod.guard_off");
    }

    private Component springLabel() {
        return Component.translatable(springReturn
                ? "ui.create_brasswire.hw_mod.spring_on"
                : "ui.create_brasswire.hw_mod.spring_off");
    }

    private Component keyedLabel() {
        return Component.translatable(keyedLock
                ? "ui.create_brasswire.hw_mod.keyed_on"
                : "ui.create_brasswire.hw_mod.keyed_off");
    }

    private void applyAndClose() {
        captureDrafts();
        int ticks = Math.max(1, Math.min(400, parseIntOr(draftDuration, 10)));
        double onVal = parseDoubleOr(draftOnVal, 1.0);
        double offVal = parseDoubleOr(draftOffVal, 0.0);
        Integer hexParsed = parseHexRgb(draftHexColor);
        int rgb = (hexParsed != null ? hexParsed : selectedColorRgb) & 0xFFFFFF;
        ControlHardwareModifiers mods = buildModifiers();

        CompoundTag cfg = new CompoundTag();
        cfg.putBoolean("Toggle", !mods.springReturn() && toggleMode);
        cfg.putInt("PulseDur", ticks);
        cfg.putDouble("OnVal", onVal);
        cfg.putDouble("OffVal", offVal);
        cfg.putInt("BtnRgb", rgb);
        cfg.putString("Label", draftLabel);
        ControlHardwareModifiersNbt.save(cfg, mods);

        PacketDistributor.sendToServer(new ModuleConfigPayload(this.pos, slot, "button", cfg));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        boolean adv = isAdvancedMode(advMemoryKey);

        graphics.drawString(font, "Configure Wire Button [#" + (slot + 1) + "]", left + 10, top + 5, 0xFBBF24, false);

        if (!adv) {
            graphics.drawString(font, "Label:", left + 10, top + 28, 0xCBD5E1, false);
            graphics.drawString(font, "Pulse (t):", left + 172, top + 51, 0xCBD5E1, false);
            graphics.drawString(font, "On Value:", left + 10, top + 78, 0x4ADE80, false);
            graphics.drawString(font, "Off Value:", left + 162, top + 78, 0x94A3B8, false);

            int dur = Math.max(1, Math.min(400, parseIntOr(durationBox != null ? durationBox.getValue() : draftDuration, 10)));
            String durInfo = toggleMode
                    ? "Toggle mode stays ON until clicked again."
                    : String.format(Locale.ROOT, "Momentary pulse: %d ticks (%.2f sec)", dur, dur / 20.0);
            graphics.drawString(font, durInfo, left + 10, top + 97, 0x94A3B8, false);

            graphics.drawString(font, "Color (#):", left + 204, top + 119, 0xCBD5E1, false);

            for (int i = 0; i < PRESET_COLORS.length; i++) {
                int bx = left + 10 + i * 24;
                graphics.fill(bx + 1, top + 134, bx + 21, top + 140, 0xFF000000 | PRESET_COLORS[i]);
            }
            graphics.fill(left + 10, top + 148, left + 306, top + 166, 0xFF1E293B);
            graphics.fill(left + 14, top + 151, left + 64, top + 163, 0xFF000000 | selectedColorRgb);
            graphics.drawString(font, String.format(Locale.ROOT, "Button Color: #%06X", selectedColorRgb),
                    left + 72, top + 153, 0xE2E8F0, false);
            graphics.drawString(font, "Wire 'Lamp' input to illuminate independently.",
                    left + 10, top + 174, 0x64748B, false);
        } else {
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.header"),
                    left + 10, top + 23, 0xFF38BDF8, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.lock_key_label"),
                    left + 10, top + 94, 0xFFCBD5E1, false);

            graphics.fill(left + 10, top + 118, left + PANEL_W - 10, top + 174, 0xFF1E293B);
            graphics.renderOutline(left + 10, top + 118, PANEL_W - 20, 56, 0x66475569);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.desc_guard"),
                    left + 16, top + 126, 0xFFE2E8F0, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.desc_spring_btn"),
                    left + 16, top + 141, 0xFFE2E8F0, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.desc_keyed"),
                    left + 16, top + 156, 0xFFE2E8F0, false);
        }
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
