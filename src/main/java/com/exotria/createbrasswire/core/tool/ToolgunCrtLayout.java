package com.exotria.createbrasswire.core.tool;

/**
 * Pure-Java geometry and virtual-canvas layout constants for the 3D Brass Toolgun's top-mounted
 * diegetic CRT screen ({@code top_crt_screen} in {@code models/item/wiring_tool.json}).
 *
 * <p>Keeping these dimensions in {@code core/} guarantees that the 3D item renderer's matrix
 * alignment stays locked to the baked JSON bezel geometry and lets unit tests validate both
 * canvas bounds and model-JSON consistency without booting Minecraft.
 */
public final class ToolgunCrtLayout {

    // Exact model-unit coordinates (0..16) of "top_crt_screen" in models/item/wiring_tool.json
    public static final float MODEL_FROM_X = 4.9f;
    public static final float MODEL_FROM_Y = 10.3f;
    public static final float MODEL_FROM_Z = 9.0f;
    public static final float MODEL_TO_X = 11.1f;
    public static final float MODEL_TO_Y = 14.7f;
    public static final float MODEL_TO_Z = 10.6f;

    public static final float PIVOT_X = 8.0f;
    public static final float PIVOT_Y = 10.3f;
    public static final float PIVOT_Z = 9.8f;
    public static final float TILT_X_DEGREES = -22.5f;

    // Inner recessed CRT glass inset inside the 32x32 brass bezel texture (3px / 32px border)
    public static final float BEZEL_INSET_FRAC = 3.0f / 32.0f;
    // Slight forward offset (+Z) in block units so the live CRT quads never z-fight with the glass face
    public static final float SURFACE_Z_OFFSET = 0.0020f;

    // Virtual pixel canvas drawn onto the inner CRT glass (matches ~1.41:1 aspect ratio)
    public static final int CANVAS_W = 160;
    public static final int CANVAS_H = 112;
    public static final int HEADER_H = 22;
    public static final int PAD = 5;

    // Oscilloscope plot area inside the virtual canvas
    public static final int SCOPE_X = 6;
    public static final int SCOPE_Y = 26;
    public static final int SCOPE_W = 148;
    public static final int SCOPE_H = 54;

    private ToolgunCrtLayout() {}

    public static float outerWidthUnits() {
        return MODEL_TO_X - MODEL_FROM_X;
    }

    public static float outerHeightUnits() {
        return MODEL_TO_Y - MODEL_FROM_Y;
    }

    public static float innerLeftUnits() {
        return MODEL_FROM_X + outerWidthUnits() * BEZEL_INSET_FRAC;
    }

    public static float innerRightUnits() {
        return MODEL_TO_X - outerWidthUnits() * BEZEL_INSET_FRAC;
    }

    public static float innerBottomUnits() {
        return MODEL_FROM_Y + outerHeightUnits() * BEZEL_INSET_FRAC;
    }

    public static float innerTopUnits() {
        return MODEL_TO_Y - outerHeightUnits() * BEZEL_INSET_FRAC;
    }

    public static float innerWidthBlocks() {
        return (innerRightUnits() - innerLeftUnits()) / 16.0f;
    }

    public static float innerHeightBlocks() {
        return (innerTopUnits() - innerBottomUnits()) / 16.0f;
    }

    public static float scaleX() {
        return innerWidthBlocks() / CANVAS_W;
    }

    public static float scaleY() {
        return innerHeightBlocks() / CANVAS_H;
    }

    /**
     * Maps a sample index {@code i} out of {@code capacity} into virtual-canvas X inside the
     * oscilloscope plot frame.
     */
    public static float scopePointX(int index, int capacity) {
        int denom = Math.max(1, capacity - 1);
        float t = Math.max(0.0f, Math.min(1.0f, (float) index / (float) denom));
        return (SCOPE_X + 3) + t * (SCOPE_W - 6);
    }

    /**
     * Maps a normalized {@code [0..1]} sample value into virtual-canvas Y inside the oscilloscope
     * plot frame (where {@code 1.0} sits near the top and {@code 0.0} sits near the bottom).
     */
    public static float scopePointY(float normalizedValue) {
        float clamped = Math.max(0.0f, Math.min(1.0f, normalizedValue));
        return (SCOPE_Y + SCOPE_H - 4) - clamped * (SCOPE_H - 8);
    }

    /**
     * Computes a bounded {@code [0..1]} telemetry bar fill fraction for any finite numeric signal.
     * Signals within {@code [-1, 1]} map linearly; larger magnitudes use a smooth asymptotic curve
     * so huge RPM/stress values still visually breathe without pegging instantly.
     */
    public static float telemetryBarFraction(double value) {
        if (!Double.isFinite(value)) {
            return 0.0f;
        }
        double abs = Math.abs(value);
        if (abs <= 1.0) {
            return (float) abs;
        }
        return (float) Math.max(0.0, Math.min(1.0, abs / (abs + 10.0)));
    }
}
