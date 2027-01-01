package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.analog.IAnalogControlHost;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import com.exotria.createbrasswire.core.analog.ControlHardwareModifiers;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.network.AnalogControlConfigPayload;
import com.exotria.createbrasswire.network.AnalogDragValuePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Shared scale-safe configuration screen for all direct-drag analog inputs
 * (3x3 micro-sliders, micro-levers, rotary selectors, and full-block cockpit controls).
 *
 * <p>Uses {@code [Simple | Adv]} progressive disclosure: Simple mode exposes range/step/detent
 * settings, while Advanced mode reveals Flip-Up Safety Guard, Spring-Return, Throttle Detents,
 * and Keyed Lock hardware modifiers.
 */
public class AnalogControlConfigScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 316;
    private static final int PANEL_H = 224;

    private final BlockPos pos;
    private final int slot;
    private final AnalogControlSpec initialSpec;
    private final double currentValue;
    private final String advMemoryKey;

    private boolean centerDetent;
    private String draftLabel;
    private String draftMin;
    private String draftMax;
    private String draftStep;
    private String draftDefault;

    private boolean safetyGuard;
    private boolean springReturn;
    private int throttleDetents;
    private boolean keyedLock;
    private String draftLockKey;

    private EditBox labelBox;
    private EditBox minBox;
    private EditBox maxBox;
    private EditBox stepBox;
    private EditBox defaultBox;
    private EditBox lockKeyBox;

    public AnalogControlConfigScreen(IAnalogControlHost host, int slot) {
        super(Component.translatable("screen.create_brasswire.analog_control_config"));
        this.pos = host.getBlockPos();
        this.slot = slot;
        this.advMemoryKey = blockMemoryKey("analog_cfg", this.pos, slot);
        AnalogControlSpec spec = host.getAnalogControlSpec(slot);
        this.initialSpec = spec == null ? AnalogControlSpec.defaultSlider() : spec;
        this.currentValue = host.getAnalogControlValue(slot);
        this.centerDetent = this.initialSpec.centerDetent();
        this.draftLabel = this.initialSpec.label();
        this.draftMin = this.initialSpec.formatValue(this.initialSpec.min());
        this.draftMax = this.initialSpec.formatValue(this.initialSpec.max());
        this.draftStep = this.initialSpec.step() <= 0.0 ? "0" : formatRaw(this.initialSpec.step());
        this.draftDefault = this.initialSpec.formatValue(this.initialSpec.defaultValue());

        ControlHardwareModifiers mods = host.getAnalogHardwareModifiers(slot);
        this.safetyGuard = mods.safetyGuard();
        this.springReturn = mods.springReturn();
        this.throttleDetents = mods.throttleDetents();
        this.keyedLock = mods.keyedLock();
        this.draftLockKey = mods.lockKey();
    }

    private void captureDrafts() {
        if (labelBox != null) draftLabel = labelBox.getValue();
        if (minBox != null) draftMin = minBox.getValue();
        if (maxBox != null) draftMax = maxBox.getValue();
        if (stepBox != null) draftStep = stepBox.getValue();
        if (defaultBox != null) draftDefault = defaultBox.getValue();
        if (lockKeyBox != null) draftLockKey = lockKeyBox.getValue();
    }

    private ControlHardwareModifiers buildModifiers() {
        String key = lockKeyBox != null ? lockKeyBox.getValue() : draftLockKey;
        return new ControlHardwareModifiers(safetyGuard, springReturn, throttleDetents, keyedLock, key);
    }

    @Override
    protected void init() {
        clearWidgets();
        labelBox = null;
        minBox = null;
        maxBox = null;
        stepBox = null;
        defaultBox = null;
        lockKeyBox = null;

        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        boolean adv = isAdvancedMode(advMemoryKey);
        boolean hasNonDefaultAdv = !buildModifiers().isDefault();

        addSimpleAdvToggle(left + PANEL_W - 72, top + 2, 66, 14, advMemoryKey, hasNonDefaultAdv, () -> {
            captureDrafts();
            init();
        });

        if (!adv) {
            initSimpleTab(left, top);
        } else {
            initAdvancedTab(left, top);
        }

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.analog_cfg.apply"),
                btn -> applyAndClose()
        ).bounds(left + 22, top + 194, 86, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.analog_cfg.reset"),
                btn -> resetLiveToDefault()
        ).bounds(left + 115, top + 194, 86, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.analog_cfg.cancel"),
                btn -> onClose()
        ).bounds(left + 208, top + 194, 86, 20).build());
    }

    private void initSimpleTab(int left, int top) {
        labelBox = new EditBox(font, left + 56, top + 26, 248, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.label"));
        labelBox.setMaxLength(ModuleConfigPolicy.MAX_LABEL_LEN);
        labelBox.setValue(draftLabel);
        labelBox.setHint(Component.translatable("ui.create_brasswire.analog_cfg.label_hint"));
        addRenderableWidget(labelBox);

        minBox = new EditBox(font, left + 56, top + 52, 94, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.min"));
        minBox.setMaxLength(16);
        minBox.setValue(draftMin);
        addRenderableWidget(minBox);

        maxBox = new EditBox(font, left + 210, top + 52, 94, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.max"));
        maxBox.setMaxLength(16);
        maxBox.setValue(draftMax);
        addRenderableWidget(maxBox);

        stepBox = new EditBox(font, left + 56, top + 78, 94, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.step"));
        stepBox.setMaxLength(16);
        stepBox.setValue(draftStep);
        addRenderableWidget(stepBox);

        defaultBox = new EditBox(font, left + 210, top + 78, 94, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.default"));
        defaultBox.setMaxLength(16);
        defaultBox.setValue(draftDefault);
        addRenderableWidget(defaultBox);

        addRenderableWidget(Button.builder(detentButtonLabel(), btn -> {
            captureDrafts();
            centerDetent = !centerDetent;
            btn.setMessage(detentButtonLabel());
        }).bounds(left + 10, top + 104, 140, 18).build());

        addRenderableWidget(Button.builder(Component.literal("0..1"), btn ->
                applyPreset("0", "1", "0", "0", false))
                .bounds(left + 158, top + 104, 34, 18).build());
        addRenderableWidget(Button.builder(Component.literal("-1..1"), btn ->
                applyPreset("-1", "1", "0", "0", true))
                .bounds(left + 194, top + 104, 36, 18).build());
        addRenderableWidget(Button.builder(Component.literal("0..15"), btn ->
                applyPreset("0", "15", "1", "0", false))
                .bounds(left + 232, top + 104, 36, 18).build());
        addRenderableWidget(Button.builder(Component.literal("0..100"), btn ->
                applyPreset("0", "100", "1", "0", false))
                .bounds(left + 270, top + 104, 36, 18).build());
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
            btn.setMessage(springLabel());
        }).bounds(left + 162, top + 36, 144, 18).build());

        addRenderableWidget(Button.builder(throttleLabel(), btn -> {
            captureDrafts();
            throttleDetents = ControlHardwareModifiers.nextThrottleDetentsPreset(throttleDetents);
            btn.setMessage(throttleLabel());
        }).bounds(left + 10, top + 62, 144, 18).build());

        addRenderableWidget(Button.builder(keyedLabel(), btn -> {
            captureDrafts();
            keyedLock = !keyedLock;
            btn.setMessage(keyedLabel());
        }).bounds(left + 162, top + 62, 144, 18).build());

        lockKeyBox = new EditBox(font, left + 76, top + 90, 230, 16,
                Component.translatable("ui.create_brasswire.hw_mod.lock_key_label"));
        lockKeyBox.setMaxLength(ControlHardwareModifiers.MAX_LOCK_KEY_LEN);
        lockKeyBox.setValue(draftLockKey);
        lockKeyBox.setHint(Component.translatable("ui.create_brasswire.hw_mod.lock_key_hint"));
        addRenderableWidget(lockKeyBox);
    }

    private Component detentButtonLabel() {
        return Component.translatable(centerDetent
                ? "ui.create_brasswire.analog_cfg.detent_on"
                : "ui.create_brasswire.analog_cfg.detent_off");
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

    private Component throttleLabel() {
        return throttleDetents <= 0
                ? Component.translatable("ui.create_brasswire.hw_mod.detents_off")
                : Component.translatable("ui.create_brasswire.hw_mod.detents_count", throttleDetents);
    }

    private Component keyedLabel() {
        return Component.translatable(keyedLock
                ? "ui.create_brasswire.hw_mod.keyed_on"
                : "ui.create_brasswire.hw_mod.keyed_off");
    }

    private void applyPreset(String min, String max, String step, String def, boolean detent) {
        captureDrafts();
        draftMin = min;
        draftMax = max;
        draftStep = step;
        draftDefault = def;
        centerDetent = detent;
        init();
    }

    private AnalogControlSpec buildPreviewSpec() {
        double min = parseDoubleOr(minBox != null ? minBox.getValue() : draftMin, initialSpec.min());
        double max = parseDoubleOr(maxBox != null ? maxBox.getValue() : draftMax, initialSpec.max());
        double step = Math.max(0.0, parseDoubleOr(stepBox != null ? stepBox.getValue() : draftStep, initialSpec.step()));
        double def = parseDoubleOr(defaultBox != null ? defaultBox.getValue() : draftDefault, initialSpec.defaultValue());
        String lbl = labelBox != null ? labelBox.getValue() : draftLabel;
        return initialSpec.withUserConfig(min, max, step, def, centerDetent, lbl);
    }

    private void applyAndClose() {
        captureDrafts();
        AnalogControlSpec spec = buildPreviewSpec();
        ControlHardwareModifiers mods = buildModifiers();
        PacketDistributor.sendToServer(new AnalogControlConfigPayload(
                pos,
                slot,
                spec.min(),
                spec.max(),
                spec.step(),
                spec.defaultValue(),
                spec.centerDetent(),
                spec.label(),
                mods
        ));
        onClose();
    }

    private void resetLiveToDefault() {
        captureDrafts();
        AnalogControlSpec spec = buildPreviewSpec();
        PacketDistributor.sendToServer(new AnalogDragValuePayload(pos, slot, spec.defaultValue(), true));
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

        Component styleName = Component.translatable(
                "ui.create_brasswire.analog_style." + initialSpec.style().serializedName());
        Component header = Component.translatable(
                "screen.create_brasswire.analog_control_config", styleName, slot + 1);
        graphics.drawString(font, header, left + 10, top + 5, 0xFFFBBF24, false);

        if (!adv) {
            graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.label"),
                    left + 10, top + 30, 0xFFCBD5E1, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.min"),
                    left + 10, top + 56, 0xFFCBD5E1, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.max"),
                    left + 162, top + 56, 0xFFCBD5E1, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.step"),
                    left + 10, top + 82, 0xFFCBD5E1, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.default"),
                    left + 162, top + 82, 0xFFCBD5E1, false);

            AnalogControlSpec preview = buildPreviewSpec();
            graphics.fill(left + 10, top + 132, left + PANEL_W - 10, top + 166, 0xFF1E293B);
            graphics.renderOutline(left + 10, top + 132, PANEL_W - 20, 34, 0x66475569);

            Component stepInfo = preview.stepCount() > 0
                    ? Component.translatable("ui.create_brasswire.analog_cfg.mode_stepped", preview.stepCount())
                    : Component.translatable("ui.create_brasswire.analog_cfg.mode_continuous");
            Component currentInfo = Component.translatable(
                    "ui.create_brasswire.analog_cfg.current_value", preview.formatValue(currentValue));
            graphics.drawString(font, stepInfo, left + 16, top + 139, 0xFF38BDF8, false);
            graphics.drawString(font, currentInfo, left + 16, top + 152, 0xFFE2E8F0, false);

            graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.controls_hint"),
                    left + 10, top + 174, 0xFF94A3B8, false);
        } else {
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.header"),
                    left + 10, top + 23, 0xFF38BDF8, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.lock_key_label"),
                    left + 10, top + 94, 0xFFCBD5E1, false);

            graphics.fill(left + 10, top + 116, left + PANEL_W - 10, top + 174, 0xFF1E293B);
            graphics.renderOutline(left + 10, top + 116, PANEL_W - 20, 58, 0x66475569);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.desc_guard"),
                    left + 16, top + 123, 0xFFE2E8F0, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.desc_spring"),
                    left + 16, top + 136, 0xFFE2E8F0, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.desc_detents"),
                    left + 16, top + 149, 0xFFE2E8F0, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.hw_mod.desc_keyed"),
                    left + 16, top + 162, 0xFFE2E8F0, false);
        }
    }

    private static double parseDoubleOr(String raw, double fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            double v = Double.parseDouble(raw.trim());
            return Double.isFinite(v) ? v : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String formatRaw(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9) {
            return Long.toString(Math.round(value));
        }
        return Double.toString(value);
    }
}
