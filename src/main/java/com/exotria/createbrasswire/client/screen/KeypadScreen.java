package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.KeypadSlotModule;
import com.exotria.createbrasswire.core.analog.KeypadLogic;
import com.exotria.createbrasswire.core.analog.KeypadLogic.KeyAction;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Scale-safe non-blurred UI for the 3x3 {@code Rotary Keypad} chip.
 * Supports both a tactile Numeric / PIN entry pad (with physical keyboard typing) and a
 * configuration tab for PIN Lock, pulse/latch output, digit masking, and label.
 */
public class KeypadScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 248;
    private static final int PANEL_H = 222;

    private final BlockPos pos;
    private final int slot;

    private boolean configTab;
    private String entryBuffer = "";

    private boolean pinMode;
    private boolean hasPinConfigured;
    private boolean pinLatch;
    private boolean hideDigits;
    private int pulseTicks;
    private double lastValue;
    private boolean matchedLatched;

    private String draftLabel;
    private String draftPin = "";
    private String draftPulseTicks;

    private EditBox labelBox;
    private EditBox pinBox;
    private EditBox pulseBox;

    public KeypadScreen(WireGateBlockEntity be, int slot, boolean openConfigTab) {
        super(Component.translatable("screen.create_brasswire.keypad"));
        this.pos = be.getBlockPos();
        this.slot = slot;
        this.configTab = openConfigTab;

        WireGateBlockEntity.ChipSlot cs = be.getSlot(slot);
        this.draftLabel = cs.getLabel();
        if (cs.getModule() instanceof KeypadSlotModule km) {
            this.pinMode = km.isPinMode();
            this.hasPinConfigured = km.hasPinConfigured();
            this.pinLatch = km.isPinLatch();
            this.hideDigits = km.isHideDigits();
            this.pulseTicks = km.getPulseTicks();
            this.lastValue = km.getLastValue();
            this.matchedLatched = km.isMatchedLatched();
        } else {
            this.pinMode = false;
            this.hasPinConfigured = false;
            this.pinLatch = false;
            this.hideDigits = true;
            this.pulseTicks = KeypadLogic.DEFAULT_PULSE_TICKS;
            this.lastValue = 0.0;
            this.matchedLatched = false;
        }
        this.draftPulseTicks = Integer.toString(this.pulseTicks);
    }

    private void captureDrafts() {
        if (labelBox != null) draftLabel = labelBox.getValue();
        if (pinBox != null) draftPin = pinBox.getValue();
        if (pulseBox != null) draftPulseTicks = pulseBox.getValue();
    }

    @Override
    protected void init() {
        clearWidgets();
        labelBox = null;
        pinBox = null;
        pulseBox = null;

        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        Button padTabBtn = Button.builder(
                Component.translatable("ui.create_brasswire.keypad.tab_pad"),
                b -> {
                    captureDrafts();
                    configTab = false;
                    init();
                }
        ).bounds(left + PANEL_W - 108, top + 2, 48, 14).build();
        padTabBtn.active = configTab;
        addRenderableWidget(padTabBtn);

        Button cfgTabBtn = Button.builder(
                Component.translatable("ui.create_brasswire.keypad.tab_config"),
                b -> {
                    captureDrafts();
                    configTab = true;
                    init();
                }
        ).bounds(left + PANEL_W - 56, top + 2, 50, 14).build();
        cfgTabBtn.active = !configTab;
        addRenderableWidget(cfgTabBtn);

        if (!configTab) {
            initPadTab(left, top);
        } else {
            initConfigTab(left, top);
        }
    }

    private void initPadTab(int left, int top) {
        int gx = left + 10;
        int gy = top + 64;
        int bw = 48;
        int bh = 28;
        int gap = 4;

        String[][] rows = {
                {"7", "8", "9"},
                {"4", "5", "6"},
                {"1", "2", "3"},
                {"\u00B1", "0", "."}
        };
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < 3; c++) {
                String lbl = rows[r][c];
                int bx = gx + c * (bw + gap);
                int by = gy + r * (bh + gap);
                Button b = Button.builder(Component.literal(lbl), btn -> {
                    if ("\u00B1".equals(lbl)) {
                        pressKey(KeyAction.SIGN_TOGGLE, ' ');
                    } else if (".".equals(lbl)) {
                        pressKey(KeyAction.DECIMAL, '.');
                    } else {
                        pressKey(KeyAction.DIGIT, lbl.charAt(0));
                    }
                }).bounds(bx, by, bw, bh).build();
                if (pinMode && ("\u00B1".equals(lbl) || ".".equals(lbl))) {
                    b.active = false;
                }
                addRenderableWidget(b);
            }
        }

        // Right action column: Backspace, Clear, Enter
        int ax = gx + 3 * (bw + gap) + 4;
        int aw = 68;
        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.keypad.key_bksp"),
                btn -> pressKey(KeyAction.BACKSPACE, ' ')
        ).bounds(ax, gy, aw, bh).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.keypad.key_clear"),
                btn -> pressKey(KeyAction.CLEAR, ' ')
        ).bounds(ax, gy + (bh + gap), aw, bh).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.keypad.key_enter"),
                btn -> submitEntry()
        ).bounds(ax, gy + 2 * (bh + gap), aw, bh * 2 + gap).build());
    }

    private void initConfigTab(int left, int top) {
        labelBox = new EditBox(font, left + 62, top + 28, 174, 16,
                Component.translatable("ui.create_brasswire.keypad.label"));
        labelBox.setMaxLength(ModuleConfigPolicy.MAX_LABEL_LEN);
        labelBox.setValue(draftLabel);
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(modeLabel(), btn -> {
            captureDrafts();
            pinMode = !pinMode;
            btn.setMessage(modeLabel());
        }).bounds(left + 10, top + 52, 228, 18).build());

        pinBox = new EditBox(font, left + 62, top + 78, 174, 16,
                Component.translatable("ui.create_brasswire.keypad.pin"));
        pinBox.setMaxLength(KeypadLogic.MAX_PIN_LEN);
        pinBox.setValue(draftPin);
        pinBox.setHint(Component.translatable(hasPinConfigured
                ? "ui.create_brasswire.keypad.pin_keep_hint"
                : "ui.create_brasswire.keypad.pin_set_hint"));
        addRenderableWidget(pinBox);

        addRenderableWidget(Button.builder(latchLabel(), btn -> {
            captureDrafts();
            pinLatch = !pinLatch;
            btn.setMessage(latchLabel());
        }).bounds(left + 10, top + 104, 228, 18).build());

        pulseBox = new EditBox(font, left + 92, top + 130, 62, 16,
                Component.translatable("ui.create_brasswire.keypad.pulse"));
        pulseBox.setMaxLength(4);
        pulseBox.setValue(draftPulseTicks);
        addRenderableWidget(pulseBox);

        addRenderableWidget(Button.builder(maskLabel(), btn -> {
            captureDrafts();
            hideDigits = !hideDigits;
            btn.setMessage(maskLabel());
        }).bounds(left + 10, top + 154, 228, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.keypad.apply"),
                btn -> applyConfigAndClose()
        ).bounds(left + 26, top + 190, 92, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.keypad.cancel"),
                btn -> onClose()
        ).bounds(left + 130, top + 190, 92, 20).build());
    }

    private Component modeLabel() {
        return Component.translatable(pinMode
                ? "ui.create_brasswire.keypad.mode_pin"
                : "ui.create_brasswire.keypad.mode_numeric");
    }

    private Component latchLabel() {
        return Component.translatable(pinLatch
                ? "ui.create_brasswire.keypad.out_latch"
                : "ui.create_brasswire.keypad.out_pulse");
    }

    private Component maskLabel() {
        return Component.translatable(hideDigits
                ? "ui.create_brasswire.keypad.mask_on"
                : "ui.create_brasswire.keypad.mask_off");
    }

    private void pressKey(KeyAction action, char digit) {
        entryBuffer = KeypadLogic.applyKey(entryBuffer, action, digit, pinMode);
    }

    private void submitEntry() {
        KeypadLogic.SubmitOutcome outcome = KeypadLogic.evaluateSubmit(entryBuffer, pinMode, "0");
        // In PIN mode, entry validity only checks non-empty digits; server verifies stored PinCode
        boolean canSubmit = pinMode ? !KeypadLogic.sanitizeEntry(entryBuffer, true).isEmpty() : outcome.valid();
        if (!canSubmit) {
            return;
        }
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Action", "submit");
        cfg.putString("Entry", entryBuffer);
        PacketDistributor.sendToServer(new ModuleConfigPayload(pos, slot, "keypad", cfg));
        entryBuffer = "";
        onClose();
    }

    private void applyConfigAndClose() {
        captureDrafts();
        int ticks = KeypadLogic.sanitizePulseTicks(parseIntOr(draftPulseTicks, KeypadLogic.DEFAULT_PULSE_TICKS));
        String sanitizedPin = KeypadLogic.sanitizePinCode(draftPin);

        CompoundTag cfg = new CompoundTag();
        cfg.putString("Action", "config");
        cfg.putBoolean("PinMode", pinMode);
        cfg.putBoolean("PinLatch", pinLatch);
        cfg.putBoolean("HideDigits", hideDigits);
        cfg.putInt("PulseTicks", ticks);
        cfg.putString("Label", draftLabel);
        if (!sanitizedPin.isEmpty()) {
            cfg.putString("PinCode", sanitizedPin);
        }
        PacketDistributor.sendToServer(new ModuleConfigPayload(pos, slot, "keypad", cfg));
        onClose();
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (!configTab) {
            if (codePoint >= '0' && codePoint <= '9') {
                pressKey(KeyAction.DIGIT, codePoint);
                return true;
            }
            if (codePoint == '.' && !pinMode) {
                pressKey(KeyAction.DECIMAL, '.');
                return true;
            }
            if (codePoint == '-' && !pinMode) {
                pressKey(KeyAction.SIGN_TOGGLE, '-');
                return true;
            }
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!configTab) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                pressKey(KeyAction.BACKSPACE, ' ');
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_DELETE) {
                pressKey(KeyAction.CLEAR, ' ');
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                submitEntry();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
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

        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.keypad", slot + 1),
                left + 10, top + 5, 0xFFFBBF24, false);

        if (!configTab) {
            // Recessed CRT display readout
            int dx = left + 10;
            int dy = top + 24;
            graphics.fill(dx, dy, dx + 228, dy + 28, 0xFF0B0F17);
            graphics.renderOutline(dx, dy, 228, 28, pinMode ? 0xFF38BDF8 : 0xFFD97706);

            String display = KeypadLogic.formatDisplayBuffer(entryBuffer, pinMode, hideDigits);
            graphics.drawCenteredString(font, display, dx + 114, dy + 10,
                    pinMode ? 0xFF38BDF8 : 0xFF4ADE80);

            Component badge = pinMode
                    ? Component.translatable(matchedLatched
                    ? "ui.create_brasswire.keypad.status_unlocked"
                    : "ui.create_brasswire.keypad.status_armed")
                    : Component.translatable("ui.create_brasswire.keypad.status_last",
                    WireValue.ofNumber(lastValue).formatCompact());
            graphics.drawString(font, badge, left + 10, top + 54,
                    pinMode ? (matchedLatched ? 0xFF4ADE80 : 0xFFF59E0B) : 0xFF94A3B8, false);

            graphics.drawString(font,
                    Component.translatable("ui.create_brasswire.keypad.pad_hint"),
                    left + 10, top + 199, 0xFF64748B, false);
        } else {
            graphics.drawString(font, Component.translatable("ui.create_brasswire.keypad.label"),
                    left + 10, top + 32, 0xFFCBD5E1, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.keypad.pin"),
                    left + 10, top + 82, 0xFFCBD5E1, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.keypad.pulse"),
                    left + 10, top + 134, 0xFFCBD5E1, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.keypad.pin_security_note"),
                    left + 10, top + 176, 0xFF64748B, false);
        }
    }

    private static int parseIntOr(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
