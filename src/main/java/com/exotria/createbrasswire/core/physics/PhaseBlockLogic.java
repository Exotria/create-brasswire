package com.exotria.createbrasswire.core.physics;

import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Locale;

/**
 * Pure-Java state, color, and rate-limited lighting math for the chunk-baked {@code Phase / Fading Block}.
 */
public final class PhaseBlockLogic {

    /** Default resonant cyan-brass tint when no custom Color wire is connected. */
    public static final int DEFAULT_COLOR_RGB = 0x38BDF8;

    /** Minimum ticks between BlockState light-level updates (10 ticks = <= 2 Hz) to protect chunk light engine. */
    public static final int MIN_LIGHT_UPDATE_INTERVAL_TICKS = 10;

    private static final int[] PALETTE_RGB = {
            0x38BDF8, // 0: Resonant Cyan
            0xF59E0B, // 1: Brass Amber
            0x34D399, // 2: Emerald
            0xEF4444, // 3: Crimson
            0xA855F7, // 4: Violet
            0xF8FAFC, // 5: White
            0x3B82F6, // 6: Cobalt Blue
            0xFB7185  // 7: Rose
    };

    private PhaseBlockLogic() {}

    /** Computes effective solid flag taking optional Invert input into account. */
    public static boolean resolveSolid(boolean solidInput, boolean invertInput) {
        return invertInput ? !solidInput : solidInput;
    }

    /** Clamps desired light level to valid Minecraft range {@code [0, 15]}. */
    public static int clampLight(double lightInput) {
        if (!Double.isFinite(lightInput)) {
            return 0;
        }
        return (int) Math.max(0L, Math.min(15L, Math.round(lightInput)));
    }

    /**
     * Enforces {@code <= 2 Hz} rate limiting on BlockState light changes so fast oscillating wire signals
     * never flood the chunk lighting engine.
     */
    public static boolean canApplyLightChange(int currentLight, int targetLight, long nowTick, long lastLightUpdateTick) {
        if (currentLight == targetLight) {
            return false;
        }
        if (lastLightUpdateTick < 0L) {
            return true;
        }
        return (nowTick - lastLightUpdateTick) >= MIN_LIGHT_UPDATE_INTERVAL_TICKS;
    }

    /**
     * Parses a flexible {@code Color (ANY)} wire input into a packed 24-bit {@code 0xRRGGBB} integer.
     * Supports:
     * <ul>
     *   <li>{@code Vec3}: normalized {@code [0..1]} or {@code [0..255]} RGB</li>
     *   <li>{@code String}: {@code "#RRGGBB"}, {@code "0xRRGGBB"}, or common color names</li>
     *   <li>{@code Number}: palette index {@code 0..7} or packed 24-bit RGB {@code > 7}</li>
     * </ul>
     */
    public static int parseColorRgb(WireValue val, int fallbackRgb) {
        if (val == null) {
            return fallbackRgb & 0xFFFFFF;
        }
        if (val.type() == com.exotria.createbrasswire.core.value.PortType.VECTOR) {
            Vec3d v = val.asVector();
            boolean unitScale = v.x() <= 1.0 && v.y() <= 1.0 && v.z() <= 1.0
                    && v.x() >= 0.0 && v.y() >= 0.0 && v.z() >= 0.0;
            double scale = unitScale ? 255.0 : 1.0;
            int r = clampByte(v.x() * scale);
            int g = clampByte(v.y() * scale);
            int b = clampByte(v.z() * scale);
            return (r << 16) | (g << 8) | b;
        }
        if (val.type() == com.exotria.createbrasswire.core.value.PortType.STRING) {
            String s = val.asString().trim();
            if (s.isEmpty()) {
                return fallbackRgb & 0xFFFFFF;
            }
            String lower = s.toLowerCase(Locale.ROOT);
            switch (lower) {
                case "cyan", "aqua" -> { return 0x38BDF8; }
                case "brass", "amber", "gold", "orange" -> { return 0xF59E0B; }
                case "green", "emerald", "lime" -> { return 0x34D399; }
                case "red", "crimson" -> { return 0xEF4444; }
                case "purple", "violet", "magenta" -> { return 0xA855F7; }
                case "white" -> { return 0xF8FAFC; }
                case "blue", "cobalt" -> { return 0x3B82F6; }
                case "yellow" -> { return 0xFACC15; }
                case "black", "dark" -> { return 0x1E293B; }
                default -> {}
            }
            String hex = lower.startsWith("#") ? lower.substring(1)
                    : (lower.startsWith("0x") ? lower.substring(2) : lower);
            if (hex.length() == 6) {
                try {
                    return Integer.parseInt(hex, 16) & 0xFFFFFF;
                } catch (NumberFormatException ignored) {
                    return fallbackRgb & 0xFFFFFF;
                }
            }
            return fallbackRgb & 0xFFFFFF;
        }
        if (val.type() == com.exotria.createbrasswire.core.value.PortType.NUMBER) {
            double n = val.asNumber();
            if (!Double.isFinite(n) || n < 0.0) {
                return fallbackRgb & 0xFFFFFF;
            }
            long rounded = Math.round(n);
            if (rounded >= 0 && rounded < PALETTE_RGB.length) {
                return PALETTE_RGB[(int) rounded];
            }
            return (int) (rounded & 0xFFFFFFL);
        }
        return fallbackRgb & 0xFFFFFF;
    }

    /** Rejects self-mimic recursion, air, and invalid IDs. */
    public static boolean isAllowedMimicId(String blockId) {
        if (blockId == null || blockId.isBlank()) {
            return false;
        }
        String lower = blockId.toLowerCase(Locale.ROOT);
        return !lower.equals("create_brasswire:phase_block")
                && !lower.equals("minecraft:air")
                && !lower.equals("minecraft:cave_air")
                && !lower.equals("minecraft:void_air");
    }

    private static int clampByte(double v) {
        if (!Double.isFinite(v)) {
            return 0;
        }
        return (int) Math.max(0L, Math.min(255L, Math.round(v)));
    }
}
