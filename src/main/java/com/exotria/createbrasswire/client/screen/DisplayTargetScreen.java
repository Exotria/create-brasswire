package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.create.WireDisplayTargetBlockEntity;
import com.exotria.createbrasswire.core.display.DisplayTextParser;
import com.exotria.createbrasswire.network.DisplayTargetConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Configuration screen for a single 3x3 chip slot on {@link WireDisplayTargetBlockEntity}.
 */
public class DisplayTargetScreen extends AbstractBrasswireScreen {

    private final WireDisplayTargetBlockEntity be;
    private final int slot;
    private int selectedLine;
    private int tokenIndex;

    private EditBox labelBox;
    private EditBox regexBox;

    public DisplayTargetScreen(WireDisplayTargetBlockEntity be, int slot) {
        super(Component.translatable("screen.create_brasswire.display_target"));
        this.be = be;
        this.slot = slot;
        WireDisplayTargetBlockEntity.TargetSlot ts = be.getSlot(slot);
        this.selectedLine = ts.getSelectedLine();
        this.tokenIndex = ts.getTokenIndex();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 310) / 2;
        int top = (height - 196) / 2;
        WireDisplayTargetBlockEntity.TargetSlot ts = be.getSlot(slot);

        labelBox = new EditBox(font, left + 56, top + 24, 242, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(ts.getLabel());
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(Component.literal("Line: " + formatLineMode(selectedLine)), btn -> {
            selectedLine = selectedLine >= 3 ? -1 : selectedLine + 1;
            btn.setMessage(Component.literal("Line: " + formatLineMode(selectedLine)));
        }).bounds(left + 10, top + 48, 140, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Number Token: #" + (tokenIndex + 1)), btn -> {
            tokenIndex = (tokenIndex + 1) % 8;
            btn.setMessage(Component.literal("Number Token: #" + (tokenIndex + 1)));
        }).bounds(left + 158, top + 48, 140, 18).build());

        regexBox = new EditBox(font, left + 10, top + 86, 288, 16, Component.literal("Optional Regex"));
        regexBox.setMaxLength(DisplayTextParser.MAX_REGEX_LENGTH);
        regexBox.setValue(ts.getRegexPattern());
        regexBox.setHint(Component.literal("Optional regex e.g. ([0-9.]+) SU"));
        addRenderableWidget(regexBox);

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 64, top + 162, 86, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 160, top + 162, 86, 20).build());
    }

    private static String formatLineMode(int line) {
        return line < 0 ? "All Joined" : "Line " + (line + 1);
    }

    private void applyAndClose() {
        PacketDistributor.sendToServer(new DisplayTargetConfigPayload(
                be.getBlockPos(), slot, selectedLine, tokenIndex, regexBox.getValue(), labelBox.getValue()
        ));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 310) / 2;
        int top = (height - 196) / 2;
        drawBrassPanel(graphics, left, top, 310, 196);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 310) / 2;
        int top = (height - 196) / 2;
        WireDisplayTargetBlockEntity.TargetSlot ts = be.getSlot(slot);

        graphics.drawString(font, "Display Target [#" + (slot + 1) + "]", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 28, 0xCBD5E1, false);
        graphics.drawString(font, "Custom Regex (blank = auto number token):", left + 10, top + 74, 0x94A3B8, false);

        String currentText = ts.getActiveText();
        DisplayTextParser.ParseResult preview = DisplayTextParser.parse(currentText, tokenIndex, regexBox.getValue());
        graphics.drawString(font, "Last Text: " + (currentText.isEmpty() ? "(none)" : currentText), left + 10, top + 114, 0xCBD5E1, false);
        graphics.drawString(font, "Parsed: " + (preview.valid() ? preview.number() : "(invalid)"), left + 10, top + 130, 0x38BDF8, false);
        graphics.drawString(font, "Point a Create Display Link at this block.", left + 10, top + 146, 0x64748B, false);
    }
}
