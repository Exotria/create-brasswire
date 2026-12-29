package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.create.WireRedstoneLinkBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaleMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.network.RedstoneLinkConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Configuration screen for a single 3x3 chip slot on {@link WireRedstoneLinkBlockEntity}.
 */
public class RedstoneLinkScreen extends AbstractBrasswireScreen {

    private final WireRedstoneLinkBlockEntity be;
    private final int slot;
    private boolean receiving;
    private boolean clearFreq = false;
    private AnalogScaleMode inScaleMode;
    private AnalogScaleMode outScaleMode;

    private EditBox labelBox;
    private EditBox inMinBox;
    private EditBox inMaxBox;
    private EditBox outMinBox;
    private EditBox outMaxBox;
    private EditBox hystBox;

    public RedstoneLinkScreen(WireRedstoneLinkBlockEntity be, int slot) {
        super(Component.translatable("screen.create_brasswire.redstone_link"));
        this.be = be;
        this.slot = slot;
        WireRedstoneLinkBlockEntity.LinkSlot ls = be.getSlot(slot);
        this.receiving = ls.isReceivingMode();
        this.inScaleMode = ls.getInputScaler().mode();
        this.outScaleMode = ls.getOutputScaler().mode();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 320) / 2;
        int top = (height - 236) / 2;
        WireRedstoneLinkBlockEntity.LinkSlot ls = be.getSlot(slot);

        labelBox = new EditBox(font, left + 56, top + 22, 252, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(ls.getLabel());
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(Component.literal("Mode: " + (receiving ? "RECEIVE" : "TRANSMIT")), btn -> {
            receiving = !receiving;
            btn.setMessage(Component.literal("Mode: " + (receiving ? "RECEIVE" : "TRANSMIT")));
        }).bounds(left + 10, top + 44, 148, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Clear Frequency"), btn -> {
            clearFreq = true;
            btn.setMessage(Component.literal("Freq Will Clear"));
        }).bounds(left + 164, top + 44, 144, 18).build());

        addRenderableWidget(Button.builder(Component.literal("In Scale: " + inScaleMode.serializedName()), btn -> {
            inScaleMode = inScaleMode.next();
            btn.setMessage(Component.literal("In Scale: " + inScaleMode.serializedName()));
        }).bounds(left + 10, top + 104, 148, 18).build());

        inMinBox = new EditBox(font, left + 166, top + 105, 66, 16, Component.literal("In Min"));
        inMinBox.setValue(String.valueOf(ls.getInputScaler().min()));
        addRenderableWidget(inMinBox);

        inMaxBox = new EditBox(font, left + 242, top + 105, 66, 16, Component.literal("In Max"));
        inMaxBox.setValue(String.valueOf(ls.getInputScaler().max()));
        addRenderableWidget(inMaxBox);

        addRenderableWidget(Button.builder(Component.literal("Out Scale: " + outScaleMode.serializedName()), btn -> {
            outScaleMode = outScaleMode.next();
            btn.setMessage(Component.literal("Out Scale: " + outScaleMode.serializedName()));
        }).bounds(left + 10, top + 134, 148, 18).build());

        outMinBox = new EditBox(font, left + 166, top + 135, 66, 16, Component.literal("Out Min"));
        outMinBox.setValue(String.valueOf(ls.getOutputScaler().min()));
        addRenderableWidget(outMinBox);

        outMaxBox = new EditBox(font, left + 242, top + 135, 66, 16, Component.literal("Out Max"));
        outMaxBox.setValue(String.valueOf(ls.getOutputScaler().max()));
        addRenderableWidget(outMaxBox);

        hystBox = new EditBox(font, left + 166, top + 162, 66, 16, Component.literal("Hysteresis"));
        hystBox.setValue(String.valueOf(ls.getOutputScaler().hysteresisDeadband()));
        addRenderableWidget(hystBox);

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 68, top + 202, 88, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 164, top + 202, 88, 20).build());
    }

    private void applyAndClose() {
        AnalogScaler inScaler = new AnalogScaler(
                inScaleMode, parseDouble(inMinBox.getValue(), 0.0), parseDouble(inMaxBox.getValue(), 15.0), 0.0);
        AnalogScaler outScaler = new AnalogScaler(
                outScaleMode,
                parseDouble(outMinBox.getValue(), 0.0),
                parseDouble(outMaxBox.getValue(), 15.0),
                parseDouble(hystBox.getValue(), 0.25)
        );
        PacketDistributor.sendToServer(new RedstoneLinkConfigPayload(
                be.getBlockPos(), slot, receiving, clearFreq, inScaler, outScaler, labelBox.getValue()
        ));
        onClose();
    }

    private static double parseDouble(String raw, double def) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ignored) {
            return def;
        }
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 320) / 2;
        int top = (height - 236) / 2;
        drawBrassPanel(graphics, left, top, 320, 236);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 320) / 2;
        int top = (height - 236) / 2;
        WireRedstoneLinkBlockEntity.LinkSlot ls = be.getSlot(slot);

        graphics.drawString(font, "Wireless Redstone Link [#" + (slot + 1) + "]", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 26, 0xCBD5E1, false);

        String f1 = clearFreq || ls.getFreqFirst().isEmpty() ? "(empty)" : ls.getFreqFirst().getHoverName().getString();
        String f2 = clearFreq || ls.getFreqSecond().isEmpty() ? "(empty)" : ls.getFreqSecond().getHoverName().getString();
        graphics.drawString(font, "Freq: [" + f1 + "] / [" + f2 + "]", left + 10, top + 70, 0x38BDF8, false);
        graphics.drawString(font, "R-click w/ item: Slot 1 | Shift+R-click: Slot 2", left + 10, top + 84, 0x94A3B8, false);
        graphics.drawString(font, "Out Hysteresis (0.0-0.49):", left + 10, top + 166, 0xCBD5E1, false);
        graphics.drawString(font, "Live RX: " + ls.getReceivedStrengthValue() + " | TX: " + ls.getTransmittedStrength(),
                left + 10, top + 185, 0xF59E0B, false);
    }
}
