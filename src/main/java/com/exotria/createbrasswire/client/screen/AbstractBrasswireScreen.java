package com.exotria.createbrasswire.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Shared base screen for all Create: Brasswire configuration GUIs.
 *
 * <p>Overrides {@link #renderBackground(GuiGraphics, int, int, float)} to draw a crisp
 * translucent dim without invoking Minecraft 1.21's Gaussian world-blur shader.
 */
public abstract class AbstractBrasswireScreen extends Screen {

    protected AbstractBrasswireScreen(Component title) {
        super(title);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0x88000000);
        renderPanelBackground(graphics, mouseX, mouseY, partialTick);
    }

    /**
     * Subclasses override this to draw their crisp dark brass panel before widgets render.
     */
    protected abstract void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);

    protected void drawBrassPanel(GuiGraphics graphics, int left, int top, int panelW, int panelH) {
        graphics.fill(left, top, left + panelW, top + panelH, 0xF2161920);
        graphics.fill(left + 1, top + 1, left + panelW - 1, top + 17, 0xFF222732);
        graphics.renderOutline(left, top, panelW, panelH, 0xFFD97706);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
