package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.Locale;

/**
 * Pure-Java math and formatting helpers for Priority 5A {@code Handheld Field Tools}:
 * <ul>
 *   <li>{@code Handheld Wireless Signal Radio} (4 Buttons, 2 Sliders, 1 Status Text Field)</li>
 *   <li>{@code Handheld Brass Laser Designator} (Click-to-Ping / Hold-to-Track)</li>
 *   <li>{@code Handheld Brass Spectrum Analyzer} (2-4 Hz active-channel sniffer &amp; direction finder)</li>
 * </ul>
 */
public final class HandheldToolsLogic {

    public static final int BUTTON_COUNT = 4;
    public static final int SLIDER_COUNT = 2;
    public static final double DESIGNATOR_MAX_RANGE = 96.0;
    public static final double SPECTRUM_SNIFF_RADIUS = 128.0;

    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    private HandheldToolsLogic() {}

    public static double clampSlider(double v) {
        if (!Double.isFinite(v)) return 0.0;
        return Math.max(0.0, Math.min(1.0, v));
    }

    public static String sanitizeRadioKey(String raw) {
        if (raw == null || raw.isBlank()) return "radio-1";
        String t = raw.trim();
        return t.length() > 32 ? t.substring(0, 32) : t;
    }

    public static String sanitizeStatus(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        return t.length() > 64 ? t.substring(0, 64) : t;
    }

    /**
     * Computes signed horizontal bearing in degrees {@code [-180, +180]} from a Minecraft player's
     * yaw ({@code 0° = South (+Z), 90° = West (-X), 180° = North (-Z), -90° = East (+X)}) toward
     * {@code targetPos}. Positive angles are to the player's right; {@code 0°} is straight ahead.
     */
    public static double computeRelativeBearingDeg(Vec3d playerPos, float playerYawDeg, Vec3d targetPos) {
        double dx = targetPos.x() - playerPos.x();
        double dz = targetPos.z() - playerPos.z();
        if (dx * dx + dz * dz < 1e-6) {
            return 0.0;
        }
        // Minecraft forward unit vector for yawDeg: (-sin(yaw), +cos(yaw))
        double yawRad = Math.toRadians(playerYawDeg);
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        // Right unit vector (90° clockwise from forward in XZ plane): (-cos(yaw), -sin(yaw))
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);

        double forwardDot = dx * fwdX + dz * fwdZ;
        double rightDot = dx * rightX + dz * rightZ;
        return Math.toDegrees(Math.atan2(rightDot, forwardDot));
    }

    /** Maps a signed relative bearing {@code [-180, +180]} to an 8-way Unicode directional arrow. */
    public static String bearingToArrow(double relativeBearingDeg) {
        double norm = ((relativeBearingDeg % 360.0) + 360.0) % 360.0;
        int octant = (int) Math.floor((norm + 22.5) / 45.0) & 7;
        return ARROWS[octant];
    }

    /** Formats a 5-segment signal strength bar like {@code "[████░]"}. */
    public static String formatSignalBar(double strength) {
        double s = clampSlider(strength);
        int filled = (int) Math.round(s * 5.0);
        StringBuilder sb = new StringBuilder(7);
        sb.append('[');
        for (int i = 0; i < 5; i++) {
            sb.append(i < filled ? '█' : '░');
        }
        sb.append(']');
        return sb.toString();
    }

    public static String formatDesignatorActionBar(boolean tracking, double distance, Vec3d hitPos, String targetLabel) {
        String mode = tracking ? "TRACK" : "PING";
        String suffix = (targetLabel == null || targetLabel.isBlank()) ? "" : " · " + targetLabel;
        return String.format(Locale.ROOT,
                "[%s] %.1fm -> (%.1f, %.1f, %.1f)%s",
                mode, distance, hitPos.x(), hitPos.y(), hitPos.z(), suffix);
    }

    public static String formatSpectrumActionBar(
            String arrow,
            double distance,
            String key,
            int channel,
            double strength,
            int totalActive
    ) {
        String extra = totalActive > 1 ? String.format(Locale.ROOT, " (+%d)", totalActive - 1) : "";
        return String.format(Locale.ROOT,
                "%s %.1fm · '%s' #%d %s%s",
                arrow, distance, key, channel, formatSignalBar(strength), extra);
    }
}
