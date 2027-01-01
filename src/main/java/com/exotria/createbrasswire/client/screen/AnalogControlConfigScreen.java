package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.analog.IAnalogControlHost;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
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
 */
public class AnalogControlConfigScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 316;
    private static final int PANEL_H = 216;

    private final BlockPos pos;
    private final int slot;
    private final AnalogControlSpec initialSpec;
    private final double currentValue;

    private boolean centerDetent;
    private String draftLabel;
    private String draftMin;
    private String draftMax;
    private String draftStep;
    private String draftDefault;

    private EditBox labelBox;
    private EditBox minBox;
    private EditBox maxBox;
    private EditBox stepBox;
    private EditBox defaultBox;

    public AnalogControlConfigScreen(IAnalogControlHost host, int slot) {
        super(Component.translatable("screen.create_brasswire.analog_control_config"));
        this.pos = host.getBlockPos();
        this.slot = slot;
        AnalogControlSpec spec = host.getAnalogControlSpec(slot);
        this.initialSpec = spec == null ? AnalogControlSpec.defaultSlider() : spec;
        this.currentValue = host.getAnalogControlValue(slot);
        this.centerDetent = this.initialSpec.centerDetent();
        this.draftLabel = this.initialSpec.label();
        this.draftMin = this.initialSpec.formatValue(this.initialSpec.min());
        this.draftMax = this.initialSpec.formatValue(this.initialSpec.max());
        this.draftStep = this.initialSpec.step() <= 0.0 ? "0" : formatRaw(this.initialSpec.step());
        this.draftDefault = this.initialSpec.formatValue(this.initialSpec.defaultValue());
    }

    private void captureDrafts() {
        if (labelBox != null) draftLabel = labelBox.getValue();
        if (minBox != null) draftMin = minBox.getValue();
        if (maxBox != null) draftMax = maxBox.getValue();
        if (stepBox != null) draftStep = stepBox.getValue();
        if (defaultBox != null) draftDefault = defaultBox.getValue();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        labelBox = new EditBox(font, left + 56, top + 24, 248, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.label"));
        labelBox.setMaxLength(ModuleConfigPolicy.MAX_LABEL_LEN);
        labelBox.setValue(draftLabel);
        labelBox.setHint(Component.translatable("ui.create_brasswire.analog_cfg.label_hint"));
        addRenderableWidget(labelBox);

        minBox = new EditBox(font, left + 56, top + 50, 94, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.min"));
        minBox.setMaxLength(16);
        minBox.setValue(draftMin);
        addRenderableWidget(minBox);

        maxBox = new EditBox(font, left + 210, top + 50, 94, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.max"));
        maxBox.setMaxLength(16);
        maxBox.setValue(draftMax);
        addRenderableWidget(maxBox);

        stepBox = new EditBox(font, left + 56, top + 76, 94, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.step"));
        stepBox.setMaxLength(16);
        stepBox.setValue(draftStep);
        addRenderableWidget(stepBox);

        defaultBox = new EditBox(font, left + 210, top + 76, 94, 16,
                Component.translatable("ui.create_brasswire.analog_cfg.default"));
        defaultBox.setMaxLength(16);
        defaultBox.setValue(draftDefault);
        addRenderableWidget(defaultBox);

        addRenderableWidget(Button.builder(detentButtonLabel(), btn -> {
            captureDrafts();
            centerDetent = !centerDetent;
            btn.setMessage(detentButtonLabel());
        }).bounds(left + 10, top + 102, 140, 18).build());

        // Quick range presets: 0..1, -1..1 (detent on), 0..15, 0..100
        addRenderableWidget(Button.builder(Component.literal("0..1"), btn ->
                applyPreset("0", "1", "0", "0", false))
                .bounds(left + 158, top + 102, 34, 18).build());
        addRenderableWidget(Button.builder(Component.literal("-1..1"), btn ->
                applyPreset("-1", "1", "0", "0", true))
                .bounds(left + 194, top + 102, 36, 18).build());
        addRenderableWidget(Button.builder(Component.literal("0..15"), btn ->
                applyPreset("0", "15", "1", "0", false))
                .bounds(left + 232, top + 102, 36, 18).build());
        addRenderableWidget(Button.builder(Component.literal("0..100"), btn ->
                applyPreset("0", "100", "1", "0", false))
                .bounds(left + 270, top + 102, 36, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.analog_cfg.apply"),
                btn -> applyAndClose()
        ).bounds(left + 22, top + 186, 86, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.analog_cfg.reset"),
                btn -> resetLiveToDefault()
        ).bounds(left + 115, top + 186, 86, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.analog_cfg.cancel"),
                btn -> onClose()
        ).bounds(left + 208, top + 186, 86, 20).build());
    }

    private Component detentButtonLabel() {
        return Component.translatable(centerDetent
                ? "ui.create_brasswire.analog_cfg.detent_on"
                : "ui.create_brasswire.analog_cfg.detent_off");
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
        AnalogControlSpec spec = buildPreviewSpec();
        PacketDistributor.sendToServer(new AnalogControlConfigPayload(
                pos,
                slot,
                spec.min(),
                spec.max(),
                spec.step(),
                spec.defaultValue(),
                spec.centerDetent(),
                spec.label()
        ));
        onClose();
    }

    private void resetLiveToDefault() {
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

        Component styleName = Component.translatable(
                "ui.create_brasswire.analog_style." + initialSpec.style().serializedName());
        Component header = Component.translatable(
                "screen.create_brasswire.analog_control_config", styleName, slot + 1);
        graphics.drawString(font, header, left + 10, top + 5, 0xFFFBBF24, false);

        graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.label"),
                left + 10, top + 28, 0xFFCBD5E1, false);
        graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.min"),
                left + 10, top + 54, 0xFFCBD5E1, false);
        graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.max"),
                left + 162, top + 54, 0xFFCBD5E1, false);
        graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.step"),
                left + 10, top + 80, 0xFFCBD5E1, false);
        graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.default"),
                left + 162, top + 80, 0xFFCBD5E1, false);

        AnalogControlSpec preview = buildPreviewSpec();
        graphics.fill(left + 10, top + 128, left + PANEL_W - 10, top + 162, 0xFF1E293B);
        graphics.renderOutline(left + 10, top + 128, PANEL_W - 20, 34, 0x66475569);

        Component stepInfo = preview.stepCount() > 0
                ? Component.translatable("ui.create_brasswire.analog_cfg.mode_stepped", preview.stepCount())
                : Component.translatable("ui.create_brasswire.analog_cfg.mode_continuous");
        Component currentInfo = Component.translatable(
                "ui.create_brasswire.analog_cfg.current_value", preview.formatValue(currentValue));
        graphics.drawString(font, stepInfo, left + 16, top + 135, 0xFF38BDF8, false);
        graphics.drawString(font, currentInfo, left + 16, top + 148, 0xFFE2E8F0, false);

        graphics.drawString(font, Component.translatable("ui.create_brasswire.analog_cfg.controls_hint"),
                left + 10, top + 169, 0xFF94A3B8, false);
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
