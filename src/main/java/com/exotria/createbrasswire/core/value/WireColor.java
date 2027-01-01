package com.exotria.createbrasswire.core.value;

import java.util.Locale;

/**
 * Pure-Java RGB color decoder/formatter shared by {@code WireIndicator}, the wireable RGB Lamp,
 * FX Emitter, Label Plates, and Holo-Projectors.
 *
 * <p>Accepts all three user-friendly signal representations on a {@link PortType#ANY} {@code Color} port:
 * <ul>
 *   <li>{@link WireValue.VectorValue} — native RGB {@code (R, G, B)} with each channel clamped to {@code [0, 255]}</li>
 *   <li>{@link WireValue.NumberValue} — packed 24-bit hex integer ({@code 0xRRGGBB})</li>
 *   <li>{@link WireValue.StringValue} — hex strings ({@code "#RRGGBB"}, {@code "0xRRGGBB"}, {@code "RRGGBB"})
 *       or common named indicator colors ({@code "red"}, {@code "amber"}, {@code "green"}, {@code "cyan"},
 *       {@code "blue"}, {@code "violet"}, {@code "brass"}, {@code "white"})</li>
 * </ul>
 */
public final class WireColor {

    public static final int DEFAULT_INDICATOR_RGB = 0x4ADE80;

    private WireColor() {}

    /**
     * Decodes a 24-bit {@code 0xRRGGBB} color from {@code value}, or returns {@code fallbackRgb}
     * if {@code value} is {@code null} or cannot be interpreted as a color.
     */
    public static int decodeRgb(WireValue value, int fallbackRgb) {
        int fallback = fallbackRgb & 0xFFFFFF;
        if (value == null) {
            return fallback;
        }
        return switch (value) {
            case WireValue.VectorValue vv -> packRgb(
                    (int) Math.round(vv.x()),
                    (int) Math.round(vv.y()),
                    (int) Math.round(vv.z())
            );
            case WireValue.NumberValue nv -> ((int) Math.round(nv.value())) & 0xFFFFFF;
            case WireValue.StringValue sv -> parseStringRgb(sv.value(), fallback);
            default -> fallback;
        };
    }

    public static int packRgb(int r, int g, int b) {
        int cr = clampByte(r);
        int cg = clampByte(g);
        int cb = clampByte(b);
        return (cr << 16) | (cg << 8) | cb;
    }

    public static int parseStringRgb(String raw, int fallbackRgb) {
        int fallback = fallbackRgb & 0xFFFFFF;
        if (raw == null) {
            return fallback;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            return fallback;
        }
        switch (s) {
            case "red", "crimson", "fault", "alarm" -> { return 0xEF4444; }
            case "amber", "orange", "warn", "warning", "caution" -> { return 0xF59E0B; }
            case "yellow" -> { return 0xFACC15; }
            case "green", "emerald", "ok" -> { return 0x34D399; }
            case "cyan", "aqua" -> { return 0x22D3EE; }
            case "blue" -> { return 0x3B82F6; }
            case "violet", "purple", "magenta" -> { return 0xA855F7; }
            case "brass", "gold" -> { return 0xD9A441; }
            case "white" -> { return 0xFFFFFF; }
            case "black", "off" -> { return 0x000000; }
            default -> {
            }
        }
        if (s.startsWith("#")) {
            s = s.substring(1);
        } else if (s.startsWith("0x")) {
            s = s.substring(2);
        }
        if (s.length() == 3) {
            // Shorthand #RGB -> #RRGGBB
            char r = s.charAt(0);
            char g = s.charAt(1);
            char b = s.charAt(2);
            s = "" + r + r + g + g + b + b;
        }
        if (s.length() != 6) {
            return fallback;
        }
        try {
            return Integer.parseInt(s, 16) & 0xFFFFFF;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public static String formatHex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    /**
     * Resolves a wireable lamp's clamped {@code 0..15} light level from its {@code Active} and
     * {@code Light} inputs (supports driving via {@code Active} alone, {@code Light} alone, or both).
     */
    public static int resolveLampLightLevel(
            boolean activeConnected,
            boolean activeTruthy,
            boolean lightConnected,
            double rawLight
    ) {
        if (!activeConnected && !lightConnected) {
            return 0;
        }
        if (activeConnected && !activeTruthy) {
            return 0;
        }
        if (!lightConnected) {
            return 15;
        }
        if (!Double.isFinite(rawLight)) {
            return 0;
        }
        return Math.max(0, Math.min(15, (int) Math.round(rawLight)));
    }

    private static int clampByte(int c) {
        return Math.max(0, Math.min(255, c));
    }
}
