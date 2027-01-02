package com.exotria.createbrasswire.client.hud;

import com.exotria.createbrasswire.content.hud.AviatorMonocleItem;
import com.exotria.createbrasswire.core.hud.WireHudLogic;
import com.exotria.createbrasswire.core.hud.WireHudLogic.ArBearing;
import com.exotria.createbrasswire.core.hud.WireHudLogic.HudBox;
import com.exotria.createbrasswire.core.hud.WireHudLogic.HudTelemetry;
import com.exotria.createbrasswire.core.hud.WireHudLogic.LinkStatus;
import com.exotria.createbrasswire.core.value.Vec3d;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 100% client-side screen-space {@code Wired HUD} overlay rendered when wearing or holding an
 * {@link AviatorMonocleItem}. Zero work when no monocle is active.
 */
public final class WireHudOverlay {

    private WireHudOverlay() {}

    public static void render(GuiGraphics gg, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.options.hideGui) {
            return;
        }
        ItemStack monocle = AviatorMonocleItem.findActiveMonocle(player);
        if (monocle.isEmpty()) {
            return;
        }
        int corner = AviatorMonocleItem.getCornerMode(monocle);
        if (corner == WireHudLogic.CORNER_HIDDEN) {
            return;
        }

        String monocleKey = AviatorMonocleItem.getHudKey(monocle);
        HudTelemetry data = ClientWireHudState.getLatest();
        boolean keyMatch = ClientWireHudState.isActive() && monocleKey.equalsIgnoreCase(data.key());
        LinkStatus status = WireHudLogic.classifyLinkStatus(
                mc.level.getGameTime(), ClientWireHudState.getLastClientGameTick(), keyMatch);

        boolean hasBar = status != LinkStatus.RED && data.barValue() >= 0.0;
        boolean hasAr = status != LinkStatus.RED && data.hasArMarker();

        int sw = gg.guiWidth();
        int sh = gg.guiHeight();
        HudBox box = WireHudLogic.computeScreenLayout(sw, sh, corner, hasBar, hasAr);

        int x = box.x();
        int y = box.y();
        int w = box.width();
        int h = box.height();

        // Translucent dark slate visor card + brass border
        gg.fill(x, y, x + w, y + h, 0xBB15191E);
        int accent = (status == LinkStatus.RED) ? 0xD94848 : data.accentRgb();
        int borderColor = 0xFF000000 | accent;
        gg.fill(x, y, x + w, y + 1, borderColor);
        gg.fill(x, y + h - 1, x + w, y + h, 0xFF8C6B2E);
        gg.fill(x, y, x + 1, y + h, 0xFF8C6B2E);
        gg.fill(x + w - 1, y, x + w, y + h, 0xFF8C6B2E);

        // Link status LED (Green / Amber / Red)
        int ledColor = switch (status) {
            case GREEN -> 0xFF4CE87A;
            case AMBER -> 0xFFF2B63D;
            case RED -> 0xFFF04848;
        };
        gg.fill(x + 4, y + 4, x + 8, y + 8, ledColor);

        Font font = mc.font;
        String header = (status == LinkStatus.RED) ? "NO LINK [" + monocleKey + "]" : data.title();
        gg.drawString(font, WireHudLogic.truncateLine(header, (w - 16) / 6), x + 11, y + 3, 0xFFF2D68A, false);

        int cy = y + 14;
        if (status == LinkStatus.RED) {
            gg.drawString(font, "Waiting for HUD Tx...", x + 5, cy, 0xFF9EA6B0, false);
            return;
        }

        int maxLineChars = Math.max(12, (w - 10) / 6);
        if (!data.line1().isEmpty()) {
            gg.drawString(font, WireHudLogic.truncateLine(data.line1(), maxLineChars), x + 5, cy, 0xFFE6EEF4, false);
        }
        cy += 10;
        if (!data.line2().isEmpty()) {
            gg.drawString(font, WireHudLogic.truncateLine(data.line2(), maxLineChars), x + 5, cy, 0xFFC8D6E0, false);
        }
        cy += 10;
        if (!data.line3().isEmpty()) {
            gg.drawString(font, WireHudLogic.truncateLine(data.line3(), maxLineChars), x + 5, cy, 0xFFAAB8C4, false);
            cy += 10;
        }

        if (hasBar) {
            int barX = x + 5;
            int barW = w - 10;
            gg.fill(barX, cy + 1, barX + barW, cy + 8, 0xFF283038);
            int fillW = (int) Math.round(barW * data.barValue());
            if (fillW > 0) {
                gg.fill(barX, cy + 1, barX + fillW, cy + 8, 0xFF000000 | accent);
            }
            if (!data.barLabel().isEmpty()) {
                gg.drawString(font, WireHudLogic.truncateLine(data.barLabel(), maxLineChars), barX + 2, cy + 1, 0xFFFFFFFF, false);
            }
            cy += 12;
        }

        if (hasAr) {
            Vec3d eye = new Vec3d(player.getX(), player.getEyeY(), player.getZ());
            ArBearing ar = WireHudLogic.projectArBearing(eye, player.getYRot(), data.arWorldPos(), data.arLabel());
            gg.drawString(font, WireHudLogic.truncateLine(ar.formatted(), maxLineChars), x + 5, cy, 0xFF7CF0D8, false);
        }
    }
}
