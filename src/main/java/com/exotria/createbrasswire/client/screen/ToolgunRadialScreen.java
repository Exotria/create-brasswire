package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.client.ClientToolgunInput;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.core.tool.RadialWheelMath;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Non-pausing, non-blurred 6-sector brass radial wheel for the Multi-Mode Brass Toolgun.
 *
 * <p>Opened by a short press of {@code Shift + Right-click}; click any sector (Left or Right click)
 * to switch modes ({@code Wire}, {@code Chip Placer}, {@code Configure}, {@code Utility}) or open
 * dedicated UI tabs ({@code Chip Browser}, {@code Settings}). Clicking inside the center hub or
 * pressing {@code Esc} closes without changing mode.
 */
public class ToolgunRadialScreen extends Screen {

    private static final int ARC_SUBDIVISIONS = 24;

    private final WiringToolSettings initialSettings;
    private final ToolgunMode initialMode;
    private final List<ToolgunMode.WheelSlot> slots;
    private int hoveredIndex = -1;
    private boolean finished = false;

    public ToolgunRadialScreen(WiringToolSettings currentSettings) {
        super(Component.translatable("screen.create_brasswire.toolgun_radial"));
        this.initialSettings = currentSettings == null ? WiringToolSettings.DEFAULT : currentSettings;
        this.initialMode = this.initialSettings.mode();
        this.slots = ToolgunMode.WheelSlot.ordered();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Light transparent tint without Minecraft 1.21's Gaussian world blur so machinery stays crisp
        graphics.fill(0, 0, width, height, 0x44000000);
    }

    private float outerRadius() {
        return Math.min(86.0f, Math.max(58.0f, Math.min(width, height) * 0.27f));
    }

    private float innerRadius() {
        return Math.max(22.0f, outerRadius() * 0.34f);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);

        float cx = width * 0.5f;
        float cy = height * 0.5f;
        float rOuter = outerRadius();
        float rInner = innerRadius();

        hoveredIndex = RadialWheelMath.pickSector(mouseX - cx, mouseY - cy, rInner, slots.size());

        Matrix4f mat = graphics.pose().last().pose();
        VertexConsumer vc = graphics.bufferSource().getBuffer(RenderType.gui());

        int count = slots.size();
        double sectorArc = (Math.PI * 2.0) / Math.max(1, count);
        double gapRad = count > 1 ? 0.045 : 0.0;

        // 1. Outer brass bezel ring
        drawArcAnnulus(vc, mat, cx, cy, rOuter + 1.0f, rOuter + 3.2f, 0.0, Math.PI * 2.0, 48, 0xE6D97706);
        // 2. Inner hub ring & dark slate hub
        drawArcAnnulus(vc, mat, cx, cy, 0.0f, rInner - 1.0f, 0.0, Math.PI * 2.0, 32, 0xE6141821);
        drawArcAnnulus(vc, mat, cx, cy, rInner - 1.5f, rInner, 0.0, Math.PI * 2.0, 32, 0xCCF59E0B);

        // 3. Individual 60-degree wedges
        for (int i = 0; i < count; i++) {
            ToolgunMode.WheelSlot slot = slots.get(i);
            boolean hovered = (i == hoveredIndex);
            boolean active = (!slot.isActionSlot() && slot.mode() == initialMode);

            double centerAngle = RadialWheelMath.sectorCenterAngleRad(i, count);
            double a0 = centerAngle - sectorArc * 0.5 + gapRad * 0.5;
            double a1 = centerAngle + sectorArc * 0.5 - gapRad * 0.5;

            int accent = slot.accentRgb();
            int fillArgb;
            float wedgeOuter = hovered ? (rOuter + 4.5f) : rOuter;
            if (hovered) {
                fillArgb = 0xE0000000 | darkenRgb(accent, 0.55f);
            } else if (active) {
                fillArgb = 0xD81E293B;
            } else {
                fillArgb = 0xCC12161F;
            }
            drawArcAnnulus(vc, mat, cx, cy, rInner + 1.5f, wedgeOuter, a0, a1, ARC_SUBDIVISIONS, fillArgb);

            // Crisp accent rim on outer edge of each wedge
            int rimArgb = hovered ? (0xFF000000 | accent) : (active ? (0xCC000000 | accent) : 0x8864748B);
            drawArcAnnulus(vc, mat, cx, cy, wedgeOuter - 3.0f, wedgeOuter, a0, a1, ARC_SUBDIVISIONS, rimArgb);
        }

        graphics.flush();

        // 4. Sector glyphs & labels
        float labelRadius = (rInner + rOuter) * 0.54f;
        for (int i = 0; i < count; i++) {
            ToolgunMode.WheelSlot slot = slots.get(i);
            boolean hovered = (i == hoveredIndex);
            boolean active = (!slot.isActionSlot() && slot.mode() == initialMode);
            double[] pt = RadialWheelMath.sectorLabelPoint(cx, cy, labelRadius, i, count);
            int lx = (int) Math.round(pt[0]);
            int ly = (int) Math.round(pt[1]);

            int accent = slot.accentRgb();
            int titleColor = hovered ? 0xFFFFFF : (active ? accent : 0xCBD5E1);
            String badge = "[" + slot.shortGlyph() + "]";
            graphics.drawCenteredString(font, badge, lx, ly - 10, 0xFF000000 | accent);
            graphics.drawCenteredString(font, Component.translatable(slot.nameTranslationKey()), lx, ly + 1, 0xFF000000 | titleColor);
        }

        // 5. Center hub text (current/hovered glyph)
        String hubGlyph = hoveredIndex >= 0 && hoveredIndex < count
                ? slots.get(hoveredIndex).shortGlyph()
                : initialMode.shortGlyph();
        int hubAccent = hoveredIndex >= 0 && hoveredIndex < count
                ? slots.get(hoveredIndex).accentRgb()
                : initialMode.accentRgb();
        graphics.drawCenteredString(font, hubGlyph, (int) cx, (int) cy - 4, 0xFF000000 | hubAccent);

        // 6. Top header & bottom description strip (scale-safe relative to wheel)
        int headerY = Math.max(8, (int) (cy - rOuter - 24));
        graphics.drawCenteredString(font,
                Component.translatable("screen.create_brasswire.toolgun_radial"),
                (int) cx, headerY, 0xFFFBBF24);

        Component descText = (hoveredIndex >= 0 && hoveredIndex < count)
                ? Component.translatable(slots.get(hoveredIndex).descriptionTranslationKey())
                : Component.translatable("toolgun.create_brasswire.radial.keep_current");
        Component hintText = Component.translatable("toolgun.create_brasswire.radial.hint");
        int descY = Math.min(height - 30, (int) (cy + rOuter + 10));
        int stripW = Math.min(width - 12, Math.max(font.width(descText), font.width(hintText)) + 16);
        int stripX = (int) cx - stripW / 2;
        graphics.fill(stripX, descY - 4, stripX + stripW, descY + 23, 0xDD121418);
        graphics.renderOutline(stripX, descY - 4, stripW, 27, 0x88D97706);
        graphics.drawCenteredString(font, descText, (int) cx, descY,
                hoveredIndex >= 0 ? 0xFFE2E8F0 : 0xFF94A3B8);
        graphics.drawCenteredString(font, hintText, (int) cx, descY + 11, 0xFF94A3B8);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            float cx = width * 0.5f;
            float cy = height * 0.5f;
            hoveredIndex = RadialWheelMath.pickSector(mouseX - cx, mouseY - cy, innerRadius(), slots.size());
            commitAndClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            cancelAndClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** Commits the clicked sector (mode switch or UI tab) and closes the radial wheel. */
    public void commitAndClose() {
        if (finished) {
            return;
        }
        finished = true;
        ClientToolgunInput.cancelGesture();
        if (hoveredIndex >= 0 && hoveredIndex < slots.size()) {
            ToolgunMode.WheelSlot selected = slots.get(hoveredIndex);
            if (selected == ToolgunMode.WheelSlot.SETTINGS) {
                ClientScreenOpener.openToolConfig(initialSettings);
                return;
            }
            if (selected == ToolgunMode.WheelSlot.CHIP_BROWSER) {
                ClientScreenOpener.openChipBrowser(initialSettings);
                return;
            }
            if (selected == ToolgunMode.WheelSlot.CHIP_PLACER && initialMode == ToolgunMode.CHIP_PLACER) {
                ClientScreenOpener.openChipBrowser(initialSettings);
                return;
            }
            if (selected.mode() != null && selected.mode() != initialMode) {
                ClientToolgunInput.applyModeSelection(selected.mode());
            }
        }
        onClose();
    }

    /** Closes the radial wheel without changing the active Toolgun mode. */
    public void cancelAndClose() {
        if (finished) {
            return;
        }
        finished = true;
        ClientToolgunInput.cancelGesture();
        onClose();
    }

    @Override
    public void removed() {
        ClientToolgunInput.cancelGesture();
        super.removed();
    }

    private static void drawArcAnnulus(
            VertexConsumer vc,
            Matrix4f mat,
            float cx,
            float cy,
            float rInner,
            float rOuter,
            double aStart,
            double aEnd,
            int steps,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        double delta = (aEnd - aStart) / Math.max(1, steps);
        for (int i = 0; i < steps; i++) {
            double t0 = aStart + i * delta;
            double t1 = aStart + (i + 1) * delta;
            float c0 = (float) Math.cos(t0);
            float s0 = (float) Math.sin(t0);
            float c1 = (float) Math.cos(t1);
            float s1 = (float) Math.sin(t1);

            vc.addVertex(mat, cx + c0 * rOuter, cy + s0 * rOuter, 0.0f).setColor(r, g, b, a);
            vc.addVertex(mat, cx + c0 * rInner, cy + s0 * rInner, 0.0f).setColor(r, g, b, a);
            vc.addVertex(mat, cx + c1 * rInner, cy + s1 * rInner, 0.0f).setColor(r, g, b, a);
            vc.addVertex(mat, cx + c1 * rOuter, cy + s1 * rOuter, 0.0f).setColor(r, g, b, a);
        }
    }

    private static int darkenRgb(int rgb, float factor) {
        int r = Math.min(255, Math.max(0, Math.round(((rgb >> 16) & 0xFF) * factor)));
        int g = Math.min(255, Math.max(0, Math.round(((rgb >> 8) & 0xFF) * factor)));
        int b = Math.min(255, Math.max(0, Math.round((rgb & 0xFF) * factor)));
        return (r << 16) | (g << 8) | b;
    }
}
