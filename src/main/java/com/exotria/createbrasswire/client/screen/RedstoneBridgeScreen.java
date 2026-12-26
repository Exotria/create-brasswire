package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaleMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.network.RedstoneBridgeConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Configuration screen for {@link RedstoneBridgeBlockEntity}: directional non-self-feedback mode,
 * comparator reading, strong power, independent input/output 0-15 scaling, and hysteresis deadband.
 */
public class RedstoneBridgeScreen extends Screen {

    private final RedstoneBridgeBlockEntity be;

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

    public RedstoneBridgeScreen(RedstoneBridgeBlockEntity be) {
        super(Component.translatable("screen.create_brasswire.redstone_bridge"));
        this.be = be;
        this.dirMode = be.getDirectionMode();
        this.comparatorMode = be.isComparatorMode();
        this.strongPower = be.isStrongPower();
        this.inScaleMode = be.getInputScaler().mode();
        this.outScaleMode = be.getOutputScaler().mode();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 310) / 2;
        int top = (height - 220) / 2;

        labelBox = new EditBox(font, left + 56, top + 20, 242, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(be.getCustomLabel());
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(Component.literal("Mode: " + dirMode.serializedName()), btn -> {
            dirMode = dirMode.next();
            btn.setMessage(Component.literal("Mode: " + dirMode.serializedName()));
        }).bounds(left + 10, top + 42, 142, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Comparator: " + (comparatorMode ? "ON" : "OFF")), btn -> {
            comparatorMode = !comparatorMode;
            btn.setMessage(Component.literal("Comparator: " + (comparatorMode ? "ON" : "OFF")));
        }).bounds(left + 158, top + 42, 140, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Strong Power: " + (strongPower ? "ON" : "OFF")), btn -> {
            strongPower = !strongPower;
            btn.setMessage(Component.literal("Strong Power: " + (strongPower ? "ON" : "OFF")));
        }).bounds(left + 10, top + 64, 142, 18).build());

        // Input scaler controls
        addRenderableWidget(Button.builder(Component.literal("In Scale: " + inScaleMode.serializedName()), btn -> {
            inScaleMode = inScaleMode.next();
            btn.setMessage(Component.literal("In Scale: " + inScaleMode.serializedName()));
        }).bounds(left + 10, top + 92, 142, 18).build());

        inMinBox = new EditBox(font, left + 160, top + 93, 64, 16, Component.literal("In Min"));
        inMinBox.setValue(String.valueOf(be.getInputScaler().min()));
        addRenderableWidget(inMinBox);

        inMaxBox = new EditBox(font, left + 234, top + 93, 64, 16, Component.literal("In Max"));
        inMaxBox.setValue(String.valueOf(be.getInputScaler().max()));
        addRenderableWidget(inMaxBox);

        // Output scaler controls
        addRenderableWidget(Button.builder(Component.literal("Out Scale: " + outScaleMode.serializedName()), btn -> {
            outScaleMode = outScaleMode.next();
            btn.setMessage(Component.literal("Out Scale: " + outScaleMode.serializedName()));
        }).bounds(left + 10, top + 122, 142, 18).build());

        outMinBox = new EditBox(font, left + 160, top + 123, 64, 16, Component.literal("Out Min"));
        outMinBox.setValue(String.valueOf(be.getOutputScaler().min()));
        addRenderableWidget(outMinBox);

        outMaxBox = new EditBox(font, left + 234, top + 123, 64, 16, Component.literal("Out Max"));
        outMaxBox.setValue(String.valueOf(be.getOutputScaler().max()));
        addRenderableWidget(outMaxBox);

        hystBox = new EditBox(font, left + 160, top + 150, 64, 16, Component.literal("Hysteresis"));
        hystBox.setValue(String.valueOf(be.getOutputScaler().hysteresisDeadband()));
        addRenderableWidget(hystBox);

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 64, top + 186, 86, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 160, top + 186, 86, 20).build());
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
                be.getBlockPos(), dirMode, comparatorMode, strongPower, inScaler, outScaler, labelBox.getValue()));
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
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int left = (width - 310) / 2;
        int top = (height - 220) / 2;

        graphics.fill(left, top, left + 310, top + 220, 0xE8161920);
        graphics.renderOutline(left, top, 310, 220, 0xFFD97706);

        graphics.drawString(font, "Analog Redstone Bridge (0-15)", left + 10, top + 6, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 24, 0xCBD5E1, false);
        graphics.drawString(font, "Min / Max", left + 160, top + 81, 0x94A3B8, false);
        graphics.drawString(font, "Out Hysteresis (0.0-0.49):", left + 10, top + 154, 0xCBD5E1, false);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
