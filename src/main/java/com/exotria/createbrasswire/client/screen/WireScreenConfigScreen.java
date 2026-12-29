package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.network.WireScreenConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Crisp non-blurred configuration UI for {@link WireScreenBlockEntity}.
 */
public class WireScreenConfigScreen extends AbstractBrasswireScreen {

    private final WireScreenBlockEntity be;
    private WireScreenLayout.ScreenMode mode;
    private WireScreenLayout.PhosphorTheme theme;
    private int decimals;

    private EditBox titleBox;
    private EditBox labelABox;
    private EditBox labelBBox;
    private EditBox labelCBox;
    private EditBox labelDBox;
    private EditBox barMinBox;
    private EditBox barMaxBox;

    public WireScreenConfigScreen(WireScreenBlockEntity be) {
        super(Component.translatable("screen.create_brasswire.wire_screen"));
        this.be = be;
        this.mode = be.getMode();
        this.theme = be.getTheme();
        this.decimals = be.getDecimals();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 320) / 2;
        int top = (height - 216) / 2;

        titleBox = new EditBox(font, left + 56, top + 24, 252, 16, Component.literal("Title"));
        titleBox.setMaxLength(WireScreenLayout.MAX_LABEL_LEN);
        titleBox.setValue(be.getCustomLabel());
        titleBox.setHint(Component.literal("Header title (blank = no header)"));
        addRenderableWidget(titleBox);

        addRenderableWidget(Button.builder(Component.literal("Mode: " + mode.displayName()), btn -> {
            mode = mode.next();
            btn.setMessage(Component.literal("Mode: " + mode.displayName()));
        }).bounds(left + 10, top + 46, 146, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Theme: " + theme.displayName()), btn -> {
            theme = theme.next();
            btn.setMessage(Component.literal("Theme: " + theme.displayName()));
        }).bounds(left + 162, top + 46, 146, 18).build());

        labelABox = new EditBox(font, left + 40, top + 72, 108, 15, Component.literal("A"));
        labelABox.setMaxLength(12);
        labelABox.setValue(be.getLabelA());
        addRenderableWidget(labelABox);

        labelBBox = new EditBox(font, left + 198, top + 72, 110, 15, Component.literal("B"));
        labelBBox.setMaxLength(12);
        labelBBox.setValue(be.getLabelB());
        addRenderableWidget(labelBBox);

        labelCBox = new EditBox(font, left + 40, top + 93, 108, 15, Component.literal("C"));
        labelCBox.setMaxLength(12);
        labelCBox.setValue(be.getLabelC());
        addRenderableWidget(labelCBox);

        labelDBox = new EditBox(font, left + 198, top + 93, 110, 15, Component.literal("D"));
        labelDBox.setMaxLength(12);
        labelDBox.setValue(be.getLabelD());
        addRenderableWidget(labelDBox);

        addRenderableWidget(Button.builder(Component.literal("Decimals: " + decimals), btn -> {
            decimals = (decimals + 1) % 5;
            btn.setMessage(Component.literal("Decimals: " + decimals));
        }).bounds(left + 10, top + 116, 100, 18).build());

        barMinBox = new EditBox(font, left + 152, top + 117, 62, 16, Component.literal("Min"));
        barMinBox.setValue(Double.toString(be.getBarMin()));
        addRenderableWidget(barMinBox);

        barMaxBox = new EditBox(font, left + 246, top + 117, 62, 16, Component.literal("Max"));
        barMaxBox.setValue(Double.toString(be.getBarMax()));
        addRenderableWidget(barMaxBox);

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 68, top + 184, 88, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 164, top + 184, 88, 20).build());
    }

    private void applyAndClose() {
        double min = parseDoubleOr(barMinBox.getValue(), 0.0);
        double max = parseDoubleOr(barMaxBox.getValue(), 100.0);
        PacketDistributor.sendToServer(new WireScreenConfigPayload(
                be.getBlockPos(),
                mode,
                theme,
                titleBox.getValue(),
                labelABox.getValue(),
                labelBBox.getValue(),
                labelCBox.getValue(),
                labelDBox.getValue(),
                decimals,
                min,
                max
        ));
        onClose();
    }

    private static double parseDoubleOr(String s, double fallback) {
        try {
            double v = Double.parseDouble(s.trim());
            return Double.isFinite(v) ? v : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 320) / 2;
        int top = (height - 216) / 2;
        drawBrassPanel(graphics, left, top, 320, 216);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 320) / 2;
        int top = (height - 216) / 2;

        graphics.drawString(font, "Configure Wire Screen", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Title:", left + 10, top + 28, 0xCBD5E1, false);
        graphics.drawString(font, "A:", left + 22, top + 76, 0x94A3B8, false);
        graphics.drawString(font, "B:", left + 180, top + 76, 0x94A3B8, false);
        graphics.drawString(font, "C:", left + 22, top + 97, 0x94A3B8, false);
        graphics.drawString(font, "D:", left + 180, top + 97, 0x94A3B8, false);
        graphics.drawString(font, "Bar:", left + 122, top + 121, 0x94A3B8, false);
        graphics.drawString(font, "to", left + 224, top + 121, 0x94A3B8, false);

        WireScreenLayout.ScreenSnapshot snap = be.getSnapshot();
        String previewText = snap.header().isEmpty() ? snap.line1() : (snap.header() + " | " + snap.line1());
        graphics.drawString(font, "Preview: " + previewText,
                left + 10, top + 144, snap.accentRgb(), false);
        graphics.drawString(font, "Delta-synced <= 5 Hz; distance & frame-capped for high FPS.",
                left + 10, top + 162, 0x64748B, false);
    }
}
