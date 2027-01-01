package com.exotria.createbrasswire.core.analog;

/**
 * Pure-Java handle quantization helpers shared by full-block cockpit controls.
 */
public final class CockpitControlMath {

    public static final int HANDLE_STEPS = 5;

    private CockpitControlMath() {}

    /** Maps a normalized {@code [0, 1]} reading onto a 5-position handle blockstate ({@code 0..4}). */
    public static int quantizeHandleStep(double norm01) {
        double clamped = Math.max(0.0, Math.min(1.0, Double.isFinite(norm01) ? norm01 : 0.0));
        return Math.max(0, Math.min(HANDLE_STEPS - 1, (int) Math.round(clamped * (HANDLE_STEPS - 1))));
    }
}
