package com.exotria.createbrasswire.core.hud;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.Locale;

/**
 * Pure-Java logic for Priority 5A {@code Wired HUD} ({@code Aviator Monocle} + {@code HUD Transmitter}).
 *
 * <p>Handles link-staleness traffic-light classification ({@code GREEN / AMBER / RED NO LINK}),
 * GUI-scale-safe screen-corner layout clamping, bar-ratio normalization, and Tactical 3D AR
 * bearing/distance projection.
 */
public final class WireHudLogic {

    public static final int FRESH_TICKS = 40;      // <= 2.0s -> GREEN
    public static final int STALE_TICKS = 100;     // 2.0s..5.0s -> AMBER, > 5.0s -> RED NO LINK
    public static final double DEFAULT_RANGE = 128.0;
    public static final int CORNER_TOP_RIGHT = 0;
    public static final int CORNER_TOP_LEFT = 1;
    public static final int CORNER_BOTTOM_RIGHT = 2;
    public static final int CORNER_HIDDEN = 3;
    public static final int CORNER_COUNT = 4;
    public static final int DEFAULT_ACCENT_RGB = 0x5CE6C8;

    private WireHudLogic() {}

    public enum LinkStatus {
        GREEN,
        AMBER,
        RED
    }

    public record HudTelemetry(
            String key,
            String title,
            String line1,
            String line2,
            String line3,
            double barValue,
            String barLabel,
            int accentRgb,
            boolean hasArMarker,
            Vec3d arWorldPos,
            String arLabel,
            long syncedGameTick
    ) {
        public static final HudTelemetry EMPTY = new HudTelemetry(
                "", "BRASSWIRE HUD", "", "", "", -1.0, "", DEFAULT_ACCENT_RGB,
                false, Vec3d.ZERO, "", -1000L);
    }

    public record HudBox(int x, int y, int width, int height) {}

    public record ArBearing(double distance, double relativeYawDeg, String arrow, String formatted) {}

    public static LinkStatus classifyLinkStatus(long nowTick, long lastSyncTick, boolean active) {
        if (!active || lastSyncTick < 0L) {
            return LinkStatus.RED;
        }
        long age = Math.max(0L, nowTick - lastSyncTick);
        if (age <= FRESH_TICKS) {
            return LinkStatus.GREEN;
        }
        if (age <= STALE_TICKS) {
            return LinkStatus.AMBER;
        }
        return LinkStatus.RED;
    }

    public static double clampBarValue(double raw) {
        if (!Double.isFinite(raw) || raw < 0.0) {
            return -1.0; // hidden
        }
        return Math.max(0.0, Math.min(1.0, raw));
    }

    public static int sanitizeAccentRgb(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_ACCENT_RGB;
        }
        int v = (int) Math.rint(raw);
        if (v <= 7) {
            return switch (v) {
                case 1 -> 0xE6B84C; // Brass Amber
                case 2 -> 0x5CE6C8; // Cyan Telemetry
                case 3 -> 0x62E67C; // Emerald Nominal
                case 4 -> 0xF05454; // Crimson Alert
                case 5 -> 0xB87AFF; // Resonant Violet
                case 6 -> 0xF0F2F5; // Crisp White
                default -> DEFAULT_ACCENT_RGB;
            };
        }
        return v & 0xFFFFFF;
    }

    public static String truncateLine(String raw, int maxChars) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.length() <= maxChars) return trimmed;
        return trimmed.substring(0, Math.max(0, maxChars - 1)) + "…";
    }

    /**
     * Computes a GUI-scale-safe bounding box anchored to the user's selected screen corner without
     * colliding with the bottom-center vanilla hotbar or going off-screen at 720p GUI Scale 3/4.
     */
    public static HudBox computeScreenLayout(int screenW, int screenH, int cornerMode, boolean hasBar, boolean hasAr) {
        int margin = 6;
        int w = Math.min(168, Math.max(108, screenW / 3));
        int h = 44 + (hasBar ? 14 : 0) + (hasAr ? 12 : 0);
        h = Math.min(h, Math.max(40, screenH - 2 * margin));

        int x;
        int y;
        switch (Math.floorMod(cornerMode, CORNER_COUNT)) {
            case CORNER_TOP_LEFT -> {
                x = margin;
                y = margin;
            }
            case CORNER_BOTTOM_RIGHT -> {
                x = Math.max(margin, screenW - w - margin);
                // Keep above bottom hotbar clearance
                y = Math.max(margin, screenH - h - 26);
            }
            default -> { // CORNER_TOP_RIGHT
                x = Math.max(margin, screenW - w - margin);
                y = margin;
            }
        }
        return new HudBox(x, y, w, h);
    }

    /** Projects a world-space AR marker position into a relative compass bearing arrow + distance string. */
    public static ArBearing projectArBearing(Vec3d eyePos, float playerYawDeg, Vec3d targetPos, String label) {
        if (eyePos == null || targetPos == null) {
            return new ArBearing(0.0, 0.0, "•", "");
        }
        double dx = targetPos.x() - eyePos.x();
        double dy = targetPos.y() - eyePos.y();
        double dz = targetPos.z() - eyePos.z();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

        // Minecraft yaw: 0 = South (+Z), 90 = West (-X), 180 = North (-Z), -90 = East (+X)
        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = ((targetYaw - playerYawDeg) % 360.0 + 540.0) % 360.0 - 180.0;

        String arrow;
        double abs = Math.abs(rel);
        if (abs <= 22.5) arrow = "▲";
        else if (abs <= 67.5) arrow = rel > 0 ? "◥" : "◤";
        else if (abs <= 112.5) arrow = rel > 0 ? "▶" : "◀";
        else if (abs <= 157.5) arrow = rel > 0 ? "◢" : "◣";
        else arrow = "▼";

        String tag = (label == null || label.isBlank()) ? "TGT" : truncateLine(label, 12);
        String formatted = String.format(Locale.ROOT, "%s %.0fm %s", arrow, dist, tag);
        return new ArBearing(dist, rel, arrow, formatted);
    }
}
