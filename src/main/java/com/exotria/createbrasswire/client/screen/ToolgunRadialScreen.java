package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.client.ClientToolgunInput;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.core.tool.RadialWheelMath;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Non-pausing, non-blurred brass radial mode wheel for the Multi-Mode Brass Toolgun.
 *
 * <p>Opened by holding {@code Shift + Right-click}; moving the cursor toward any sector and
 * releasing the Use key (or left-clicking a sector) commits the selected {@link ToolgunMode}.
 * Releasing inside the center deadzone or pressing {@code Esc} keeps the current mode unchanged.
 */
public class ToolgunRadialScreen extends Screen {

    private static final int ARC_SUBDIVISIONS = 24;

    private final ToolgunMode initialMode;
    private final List<ToolgunMode> modes;
    private int hoveredIndex = -1;
    private boolean finished = false;

    public ToolgunRadialScreen(WiringToolSettings currentSettings) {
        super(Component.translatable("screen.create_brasswire.toolgun_radial"));
        this.initialMode = currentSettings == null ? ToolgunMode.WIRE : currentSettings.mode();
        this.modes = ToolgunMode.wheelModes();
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
        return Math.min(82.0f, Math.max(54.0f, Math.min(width, height) * 0.26f));
    }

    private float innerRadius() {
        return Math.max(20.0f, outerRadius() * 0.34f);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);

        float cx = width * 0.5f;
        float cy = height * 0.5f;
        float rOuter = outerRadius();
        float rInner = innerRadius();

        hoveredIndex = RadialWheelMath.pickSector(mouseX - cx, mouseY - cy, rInner, modes.size());

        Matrix4f mat = graphics.pose().last().pose();
        VertexConsumer vc = graphics.bufferSource().getBuffer(RenderType.gui());

        int count = modes.size();
        double sectorArc = (Math.PI * 2.0) / Math.max(1, count);
        double gapRad = count > 1 ? 0.045 : 0.0;

        // 1. Outer brass bezel ring
        drawArcAnnulus(vc, mat, cx, cy, rOuter + 1.0f, rOuter + 3.2f, 0.0, Math.PI * 2.0, 48, 0xE6D97706);
        // 2. Inner hub ring & dark slate hub
        drawArcAnnulus(vc, mat, cx, cy, 0.0f, rInner - 1.0f, 0.0, Math.PI * 2.0, 32, 0xE6141821);
        drawArcAnnulus(vc, mat, cx, cy, rInner - 1.5f, rInner, 0.0, Math.PI * 2.0, 32, 0xCCF59E0B);

        // 3. Individual mode wedges
        for (int i = 0; i < count; i++) {
            ToolgunMode mode = modes.get(i);
            boolean hovered = (i == hoveredIndex);
            boolean active = (mode == initialMode);

            double centerAngle = RadialWheelMath.sectorCenterAngleRad(i, count);
            double a0 = centerAngle - sectorArc * 0.5 + gapRad * 0.5;
            double a1 = centerAngle + sectorArc * 0.5 - gapRad * 0.5;

            int accent = mode.accentRgb();
            int fillArgb;
            float wedgeOuter = hovered ? (rOuter + 4.0f) : rOuter;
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
        float labelRadius = (rInner + rOuter) * 0.52f;
        for (int i = 0; i < count; i++) {
            ToolgunMode mode = modes.get(i);
            boolean hovered = (i == hoveredIndex);
            boolean active = (mode == initialMode);
            double[] pt = RadialWheelMath.sectorLabelPoint(cx, cy, labelRadius, i, count);
            int lx = (int) Math.round(pt[0]);
            int ly = (int) Math.round(pt[1]);

            int accent = mode.accentRgb();
            int titleColor = hovered ? 0xFFFFFF : (active ? accent : 0xCBD5E1);
            String badge = "[" + mode.shortGlyph() + "]";
            graphics.drawCenteredString(font, badge, lx, ly - 10, 0xFF000000 | accent);
            graphics.drawCenteredString(font, Component.translatable(mode.nameTranslationKey()), lx, ly + 1, 0xFF000000 | titleColor);
        }

        // 5. Center hub text (current/hovered mode symbol)
        ToolgunMode focusMode = hoveredIndex >= 0 && hoveredIndex < count ? modes.get(hoveredIndex) : initialMode;
        graphics.drawCenteredString(font, focusMode.shortGlyph(), (int) cx, (int) cy - 4, 0xFF000000 | focusMode.accentRgb());

        // 6. Top header & bottom description strip (scale-safe relative to wheel)
        int headerY = Math.max(8, (int) (cy - rOuter - 24));
        graphics.drawCenteredString(font,
                Component.translatable("screen.create_brasswire.toolgun_radial"),
                (int) cx, headerY, 0xFFFBBF24);

        Component descText = (hoveredIndex >= 0 && hoveredIndex < count)
                ? Component.translatable(modes.get(hoveredIndex).descriptionTranslationKey())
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
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            float cx = width * 0.5f;
            float cy = height * 0.5f;
            hoveredIndex = RadialWheelMath.pickSector(mouseX - cx, mouseY - cy, innerRadius(), modes.size());
            commitAndClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        Minecraft mc = Minecraft.getInstance();
        InputConstants.Key useKey = mc.options.keyUse.getKey();
        if (useKey.getType() == InputConstants.Type.MOUSE && useKey.getValue() == button) {
            float cx = width * 0.5f;
            float cy = height * 0.5f;
            hoveredIndex = RadialWheelMath.pickSector(mouseX - cx, mouseY - cy, innerRadius(), modes.size());
            commitAndClose();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        Minecraft mc = Minecraft.getInstance();
        InputConstants.Key useKey = mc.options.keyUse.getKey();
        if (useKey.getType() == InputConstants.Type.KEYSYM && useKey.getValue() == keyCode) {
            commitAndClose();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            cancelAndClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** Commits the hovered mode (if outside center deadzone) and closes the radial wheel. */
    public void commitAndClose() {
        if (finished) {
            return;
        }
        finished = true;
        ClientToolgunInput.cancelGesture();
        if (hoveredIndex >= 0 && hoveredIndex < modes.size()) {
            ToolgunMode selected = modes.get(hoveredIndex);
            if (selected != initialMode) {
                ClientToolgunInput.applyModeSelection(selected);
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

            // Counter-clockwise quad order in screen coordinates (+Y down) matching GuiGraphics#fill
            vc.addVertex(mat, cx + c0 * rOuter, cy + s0 * rOuter, 0.0f).setColor(r, g, b, a);
            vc.addVertex(mat, cx + c0 * rInner, cy + s0 * rInner, 0.0f).setColor(r, g, b, a);
            vc.addVertex(mat, cx + c1 * rInner, cy + s1 * rInner, 0.0f).setColor(r, g, b, a);
            vc.addVertex(mat, cx + c1 * rOuter, cy + s1 * rOuter, 0.0f).setColor(r, g, b, a);
        }
    }

    private static int darkenRgb(int rgb, float factor) {
        int r = Math.min(255, Math.max(0, Math.round(((rgb >>> 16) & 0xFF) * factor)));
        int g = Math.min(255, Math.max(0, Math.round(((rgb >>> 8) & 0xFF) * factor)));
        int b = Math.min(255, Math.max(0, Math.round((rgb & 0xFF) * factor)));
        return (r << 16) | (g << 8) | b;
    }
}
