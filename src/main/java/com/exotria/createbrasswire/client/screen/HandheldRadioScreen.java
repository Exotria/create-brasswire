package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.tool.HandheldSignalRadioItem;
import com.exotria.createbrasswire.core.tool.HandheldToolsLogic;
import com.exotria.createbrasswire.network.HandheldRadioUpdatePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/**
 * Scale-safe non-blurred GUI ({@code 320x212px}, fits 720p GUI Scale 3 cleanly) for the
 * {@code Handheld Wireless Signal Radio}: Channel key, {@code 4x Buttons}, {@code 2x Sliders},
 * and {@code 1x Status Text Field}, sending event-driven updates immediately.
 */
public class HandheldRadioScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 320;
    private static final int PANEL_H = 212;

    private final boolean offhand;
    private String networkKey;
    private int buttonsMask;
    private float sliderA;
    private float sliderB;
    private String statusText;

    private EditBox keyBox;
    private EditBox statusBox;

    public HandheldRadioScreen(boolean offhand, ItemStack stack) {
        super(Component.translatable("screen.create_brasswire.handheld_radio"));
        this.offhand = offhand;
        this.networkKey = HandheldSignalRadioItem.getNetworkKey(stack);
        this.buttonsMask = HandheldSignalRadioItem.getButtonsMask(stack);
        this.sliderA = HandheldSignalRadioItem.getSliderA(stack);
        this.sliderB = HandheldSignalRadioItem.getSliderB(stack);
        this.statusText = HandheldSignalRadioItem.getStatusText(stack);
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        keyBox = new EditBox(font, left + 74, top + 24, 156, 18, Component.translatable("ui.create_brasswire.radio.key"));
        keyBox.setMaxLength(32);
        keyBox.setValue(networkKey);
        addRenderableWidget(keyBox);

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.radio.send"),
                b -> sendUpdate()
        ).bounds(left + 236, top + 24, 74, 18).build());

        // 4x Tactile Toggle Buttons (Channels 0..3)
        int btnY = top + 56;
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            boolean on = (buttonsMask & (1 << idx)) != 0;
            addRenderableWidget(Button.builder(
                    Component.translatable(on
                            ? "ui.create_brasswire.radio.btn_on"
                            : "ui.create_brasswire.radio.btn_off", idx + 1),
                    b -> {
                        buttonsMask ^= (1 << idx);
                        sendUpdate();
                        init();
                    }
            ).bounds(left + 10 + i * 76, btnY, 72, 20).build());
        }

        // Slider A (Channel 4) step controls + clickable bar
        int sAY = top + 92;
        addRenderableWidget(Button.builder(Component.literal("-"), b -> {
            sliderA = (float) HandheldToolsLogic.clampSlider(sliderA - 0.1);
            sendUpdate();
        }).bounds(left + 10, sAY, 20, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> {
            sliderA = (float) HandheldToolsLogic.clampSlider(sliderA + 0.1);
            sendUpdate();
        }).bounds(left + 290, sAY, 20, 18).build());

        // Slider B (Channel 5) step controls + clickable bar
        int sBY = top + 122;
        addRenderableWidget(Button.builder(Component.literal("-"), b -> {
            sliderB = (float) HandheldToolsLogic.clampSlider(sliderB - 0.1);
            sendUpdate();
        }).bounds(left + 10, sBY, 20, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> {
            sliderB = (float) HandheldToolsLogic.clampSlider(sliderB + 0.1);
            sendUpdate();
        }).bounds(left + 290, sBY, 20, 18).build());

        // 1x Status Text Field (Channel 6)
        statusBox = new EditBox(font, left + 74, top + 154, 236, 18, Component.translatable("ui.create_brasswire.radio.status"));
        statusBox.setMaxLength(64);
        statusBox.setValue(statusText);
        addRenderableWidget(statusBox);

        addRenderableWidget(Button.builder(
                Component.translatable("gui.done"),
                b -> {
                    sendUpdate();
                    onClose();
                }
        ).bounds(left + 90, top + PANEL_H - 26, 140, 18).build());
    }

    private void sendUpdate() {
        if (keyBox != null) networkKey = HandheldToolsLogic.sanitizeRadioKey(keyBox.getValue());
        if (statusBox != null) statusText = HandheldToolsLogic.sanitizeStatus(statusBox.getValue());
        PacketDistributor.sendToServer(new HandheldRadioUpdatePayload(
                offhand, networkKey, buttonsMask, sliderA, sliderB, statusText
        ));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (handleSliderDrag(mouseX, mouseY)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (handleSliderDrag(mouseX, mouseY)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    private boolean handleSliderDrag(double mx, double my) {
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        int barX = left + 36;
        int barW = 248;
        if (mx >= barX && mx <= barX + barW) {
            float ratio = (float) HandheldToolsLogic.clampSlider((mx - barX) / (double) barW);
            int sAY = top + 92;
            int sBY = top + 122;
            if (my >= sAY && my <= sAY + 18) {
                sliderA = ratio;
                sendUpdate();
                return true;
            }
            if (my >= sBY && my <= sBY + 18) {
                sliderB = ratio;
                sendUpdate();
                return true;
            }
        }
        return false;
    }

    @Override
    protected void renderPanelBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        g.fill(left, top, left + PANEL_W, top + PANEL_H, 0xEE181A20);
        g.renderOutline(left, top, PANEL_W, PANEL_H, 0xFFD99B38);
        g.drawString(font, title, left + 10, top + 8, 0xFFF2C86B);

        g.drawString(font, Component.translatable("ui.create_brasswire.radio.key"), left + 10, top + 29, 0xFFCBD5E1);
        g.drawString(font, Component.translatable("ui.create_brasswire.radio.status"), left + 10, top + 159, 0xFFCBD5E1);

        drawSliderBar(g, left + 36, top + 92, 248, 18, sliderA, "Slider A (Ch 4)");
        drawSliderBar(g, left + 36, top + 122, 248, 18, sliderB, "Slider B (Ch 5)");
    }

    private void drawSliderBar(GuiGraphics g, int x, int y, int w, int h, float val, String label) {
        g.fill(x, y, x + w, y + h, 0xCC0D1117);
        int fillW = Math.round(w * val);
        g.fill(x + 1, y + 1, x + Math.max(1, fillW - 1), y + h - 1, 0xFF0EA5E9);
        g.renderOutline(x, y, w, h, 0xFF64748B);
        String txt = String.format(Locale.ROOT, "%s: %.2f", label, val);
        g.drawString(font, txt, x + 6, y + 5, 0xFFF8FAFC);
    }
}
