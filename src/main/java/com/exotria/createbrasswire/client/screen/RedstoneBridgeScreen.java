package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaleMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.network.RedstoneBridgeConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Configuration screen for a single 3x3 chip slot on {@link RedstoneBridgeBlockEntity}.
 */
public class RedstoneBridgeScreen extends AbstractBrasswireScreen {

    private final RedstoneBridgeBlockEntity be;
    private final int slot;

    private RedstoneBridgeBlockEntity.DirectionMode dirMode;
    private boolean comparatorMode;
    private boolean strongPower;
    private AnalogScaleMode inScaleMode;
    private AnalogScaleMode outScaleMode;

    private EditBox inMinBox;
    private EditBox inMaxBox;
    private EditBox outMinBox;
    private EditBox outMaxBox;
    private EditBox hystBox;
    private EditBox labelBox;

    public RedstoneBridgeScreen(RedstoneBridgeBlockEntity be, int slot) {
        super(Component.translatable("screen.create_brasswire.redstone_bridge"));
        this.be = be;
        this.slot = slot;
        RedstoneBridgeBlockEntity.BridgeSlot bs = be.getSlot(slot);
        this.dirMode = bs.getDirectionMode();
        this.comparatorMode = bs.isComparatorMode();
        this.strongPower = bs.isStrongPower();
        this.inScaleMode = bs.getInputScaler().mode();
        this.outScaleMode = bs.getOutputScaler().mode();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 320) / 2;
        int top = (height - 236) / 2;
        RedstoneBridgeBlockEntity.BridgeSlot bs = be.getSlot(slot);

        labelBox = new EditBox(font, left + 56, top + 22, 252, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(bs.getLabel());
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(Component.literal("Mode: " + dirMode.serializedName()), btn -> {
            dirMode = dirMode.next();
            btn.setMessage(Component.literal("Mode: " + dirMode.serializedName()));
        }).bounds(left + 10, top + 44, 148, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Comparator: " + (comparatorMode ? "ON" : "OFF")), btn -> {
            comparatorMode = !comparatorMode;
            btn.setMessage(Component.literal("Comparator: " + (comparatorMode ? "ON" : "OFF")));
        }).bounds(left + 164, top + 44, 144, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Strong Power: " + (strongPower ? "ON" : "OFF")), btn -> {
            strongPower = !strongPower;
            btn.setMessage(Component.literal("Strong Power: " + (strongPower ? "ON" : "OFF")));
        }).bounds(left + 10, top + 66, 148, 18).build());

        addRenderableWidget(Button.builder(Component.literal("In Scale: " + inScaleMode.serializedName()), btn -> {
            inScaleMode = inScaleMode.next();
            btn.setMessage(Component.literal("In Scale: " + inScaleMode.serializedName()));
        }).bounds(left + 10, top + 106, 148, 18).build());

        inMinBox = new EditBox(font, left + 166, top + 107, 66, 16, Component.literal("In Min"));
        inMinBox.setValue(String.valueOf(bs.getInputScaler().min()));
        addRenderableWidget(inMinBox);

        inMaxBox = new EditBox(font, left + 242, top + 107, 66, 16, Component.literal("In Max"));
        inMaxBox.setValue(String.valueOf(bs.getInputScaler().max()));
        addRenderableWidget(inMaxBox);

        addRenderableWidget(Button.builder(Component.literal("Out Scale: " + outScaleMode.serializedName()), btn -> {
            outScaleMode = outScaleMode.next();
            btn.setMessage(Component.literal("Out Scale: " + outScaleMode.serializedName()));
        }).bounds(left + 10, top + 136, 148, 18).build());

        outMinBox = new EditBox(font, left + 166, top + 137, 66, 16, Component.literal("Out Min"));
        outMinBox.setValue(String.valueOf(bs.getOutputScaler().min()));
        addRenderableWidget(outMinBox);

        outMaxBox = new EditBox(font, left + 242, top + 137, 66, 16, Component.literal("Out Max"));
        outMaxBox.setValue(String.valueOf(bs.getOutputScaler().max()));
        addRenderableWidget(outMaxBox);

        hystBox = new EditBox(font, left + 166, top + 164, 66, 16, Component.literal("Hysteresis"));
        hystBox.setValue(String.valueOf(bs.getOutputScaler().hysteresisDeadband()));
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
        PacketDistributor.sendToServer(new RedstoneBridgeConfigPayload(
                be.getBlockPos(), slot, dirMode, comparatorMode, strongPower, inScaler, outScaler, labelBox.getValue()));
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
        RedstoneBridgeBlockEntity.BridgeSlot bs = be.getSlot(slot);

        graphics.drawString(font, "Analog Redstone Bridge [#" + (slot + 1) + "]", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 26, 0xCBD5E1, false);

        String modeHint = switch (dirMode) {
            case WRITE -> "WRITE: emits on ALL 6 sides (connect OutStrength)";
            case READ -> "READ: reads all sides / comparator -> InStrength";
            case DIRECTIONAL_SPLIT -> "SPLIT: reads back (green) -> emits front arrow (red)";
        };
        graphics.drawString(font, modeHint, left + 10, top + 89, 0x94A3B8, false);
        graphics.drawString(font, "Min / Max", left + 166, top + 96, 0x94A3B8, false);
        graphics.drawString(font, "Out Hysteresis (0.0-0.49):", left + 10, top + 168, 0xCBD5E1, false);
        graphics.drawString(font, "Live In: " + bs.getLastInputStrength() + "  Out: " + bs.getEmittedStrength(),
                left + 10, top + 186, 0xF59E0B, false);
    }
}
