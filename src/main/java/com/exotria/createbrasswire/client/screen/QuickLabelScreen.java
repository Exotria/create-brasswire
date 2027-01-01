package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.network.ToolgunSpecialActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Minimal, crisp 1-click custom label editor opened by the Brass Toolgun's {@code Label Tool}
 * sub-mode on any occupied Brasswire chip.
 */
public class QuickLabelScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 280;
    private static final int PANEL_H = 104;

    private final BlockPos pos;
    private final int slot;
    private final String initialLabel;
    private final String chipTitle;

    private EditBox labelBox;

    public QuickLabelScreen(BlockPos pos, int slot, String initialLabel, String chipTitle) {
        super(Component.translatable("screen.create_brasswire.quick_label"));
        this.pos = pos;
        this.slot = slot;
        this.initialLabel = initialLabel == null ? "" : initialLabel;
        this.chipTitle = chipTitle == null ? "" : chipTitle;
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_W) / 2;
        int top = (height - PANEL_H) / 2;

        labelBox = new EditBox(font, left + 12, top + 36, PANEL_W - 24, 18,
                Component.translatable("ui.create_brasswire.quick_label.field"));
        labelBox.setMaxLength(48);
        labelBox.setValue(initialLabel);
        labelBox.setHint(Component.translatable("ui.create_brasswire.quick_label.hint"));
        addRenderableWidget(labelBox);
        setInitialFocus(labelBox);
        labelBox.setFocused(true);

        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.quick_label.apply"),
                btn -> applyAndClose(labelBox.getValue()))
                .bounds(left + 12, top + 70, 90, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.quick_label.clear"),
                btn -> applyAndClose(""))
                .bounds(left + 108, top + 70, 74, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),
                btn -> onClose())
                .bounds(left + 188, top + 70, 80, 20).build());
    }

    private void applyAndClose(String text) {
        String clean = text == null ? "" : text.trim();
        PacketDistributor.sendToServer(new ToolgunSpecialActionPayload(
                ToolgunSpecialActionPayload.Action.SET_QUICK_LABEL,
                pos,
                slot,
                0,
                clean
        ));
        onClose();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            applyAndClose(labelBox != null ? labelBox.getValue() : "");
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = (height - PANEL_H) / 2;

        graphics.fill(left, top, left + PANEL_W, top + PANEL_H, 0xEE14181F);
        graphics.renderOutline(left, top, PANEL_W, PANEL_H, 0xFFD9A441);

        graphics.drawString(font, title, left + 12, top + 10, 0xFFFBBF24, false);
        if (!chipTitle.isEmpty()) {
            String trimmed = font.plainSubstrByWidth(chipTitle, PANEL_W - 24);
            graphics.drawString(font, trimmed, left + 12, top + 22, 0xFF94A3B8, false);
        }
    }
}
