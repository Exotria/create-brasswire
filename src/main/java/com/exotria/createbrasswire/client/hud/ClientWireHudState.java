package com.exotria.createbrasswire.client.hud;

import com.exotria.createbrasswire.core.hud.WireHudLogic.HudTelemetry;
import net.minecraft.client.Minecraft;

/**
 * Client-side cache of the latest {@code Wired HUD} packet received for the player's
 * {@code Aviator Monocle}. Cleared on disconnect.
 */
public final class ClientWireHudState {

    private static boolean active = false;
    private static HudTelemetry latest = HudTelemetry.EMPTY;
    private static long lastClientGameTick = -1000L;

    private ClientWireHudState() {}

    public static void applyPacket(boolean isActive, HudTelemetry telemetry) {
        active = isActive;
        Minecraft mc = Minecraft.getInstance();
        long tick = (mc.level != null) ? mc.level.getGameTime() : 0L;
        lastClientGameTick = tick;
        latest = new HudTelemetry(
                telemetry.key(),
                telemetry.title(),
                telemetry.line1(),
                telemetry.line2(),
                telemetry.line3(),
                telemetry.barValue(),
                telemetry.barLabel(),
                telemetry.accentRgb(),
                telemetry.hasArMarker(),
                telemetry.arWorldPos(),
                telemetry.arLabel(),
                tick
        );
    }

    public static boolean isActive() {
        return active;
    }

    public static HudTelemetry getLatest() {
        return latest;
    }

    public static long getLastClientGameTick() {
        return lastClientGameTick;
    }

    public static void reset() {
        active = false;
        latest = HudTelemetry.EMPTY;
        lastClientGameTick = -1000L;
    }
}
