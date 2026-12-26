package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.create.WireDisplaySourceBlockEntity;
import com.exotria.createbrasswire.core.display.DisplayTextFormatter;
import com.exotria.createbrasswire.network.DisplaySourceConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Configuration screen for {@link WireDisplaySourceBlockEntity}.
 */
public class DisplaySourceScreen extends AbstractBrasswireScreen {

    private final WireDisplaySourceBlockEntity be;
    private int decimals;
    private DisplayTextFormatter.TemplateMode templateMode;

    private EditBox labelBox;
    private EditBox prefixBox;

    public DisplaySourceScreen(WireDisplaySourceBlockEntity be) {
        super(Component.translatable("screen.create_brasswire.display_source"));
        this.be = be;
        this.decimals = be.getDecimals();
        this.templateMode = be.getTemplateMode();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 300) / 2;
        int top = (height - 180) / 2;

        labelBox = new EditBox(font, left + 56, top + 24, 232, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(be.getCustomLabel());
        addRenderableWidget(labelBox);

        prefixBox = new EditBox(font, left + 56, top + 48, 232, 16, Component.literal("Prefix"));
        prefixBox.setMaxLength(32);
        prefixBox.setValue(be.getStaticPrefix());
        prefixBox.setHint(Component.literal("Static prefix (e.g. RPM, Alt)"));
        addRenderableWidget(prefixBox);

        addRenderableWidget(Button.builder(Component.literal("Decimals: " + decimals), btn -> {
            decimals = (decimals + 1) % 5;
            btn.setMessage(Component.literal("Decimals: " + decimals));
        }).bounds(left + 10, top + 74, 128, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Fmt: " + templateMode.preview()), btn -> {
            templateMode = templateMode.next();
            btn.setMessage(Component.literal("Fmt: " + templateMode.preview()));
        }).bounds(left + 144, top + 74, 144, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 58, top + 146, 86, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 154, top + 146, 86, 20).build());
    }

    private void applyAndClose() {
        PacketDistributor.sendToServer(new DisplaySourceConfigPayload(
                be.getBlockPos(), prefixBox.getValue(), decimals, templateMode, labelBox.getValue()
        ));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 300) / 2;
        int top = (height - 180) / 2;
        drawBrassPanel(graphics, left, top, 300, 180);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 300) / 2;
        int top = (height - 180) / 2;

        graphics.drawString(font, "Create Display Source Bridge", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 28, 0xCBD5E1, false);
        graphics.drawString(font, "Prefix:", left + 10, top + 52, 0xCBD5E1, false);
        graphics.drawString(font, "Live Output: " + be.getFormattedLine(), left + 10, top + 104, 0x38BDF8, false);
        graphics.drawString(font, "Place a Create Display Link on this block.", left + 10, top + 122, 0x64748B, false);
    }
}
