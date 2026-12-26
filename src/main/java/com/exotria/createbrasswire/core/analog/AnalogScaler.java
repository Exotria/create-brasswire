package com.exotria.createbrasswire.core.analog;

import com.exotria.createbrasswire.core.value.WireValue;

/**
 * Converts cleanly between Minecraft analog Redstone strength (0-15) and continuous wire values,
 * supporting Raw 0-15, Normalized 0-1, Custom [min, max], and anti-chatter hysteresis deadband.
 */
public record AnalogScaler(
        AnalogScaleMode mode,
        double min,
        double max,
        double hysteresisDeadband
) {
    public static final AnalogScaler DEFAULT_RAW = new AnalogScaler(AnalogScaleMode.RAW_0_15, 0.0, 15.0, 0.25);
    public static final AnalogScaler DEFAULT_RAW_EXACT = new AnalogScaler(AnalogScaleMode.RAW_0_15, 0.0, 15.0, 0.0);

    public AnalogScaler {
        mode = mode == null ? AnalogScaleMode.RAW_0_15 : mode;
        min = WireValue.sanitize(min);
        max = WireValue.sanitize(max);
        hysteresisDeadband = Math.max(0.0, Math.min(0.49, WireValue.sanitize(hysteresisDeadband)));
    }

    /**
     * Converts an integer Redstone strength (clamped to 0..15) into a continuous wire number.
     */
    public double toWireNumber(int redstoneStrength) {
        int clamped = Math.max(0, Math.min(15, redstoneStrength));
        return switch (mode) {
            case RAW_0_15 -> clamped;
            case NORMALIZED_0_1 -> clamped / 15.0;
            case CUSTOM_RANGE -> {
                if (Math.abs(max - min) <= 1e-12) {
                    yield min;
                }
                yield min + (clamped / 15.0) * (max - min);
            }
        };
    }

    /**
     * Maps a continuous wire number to continuous [0.0, 15.0] Redstone space before quantization.
     */
    public double toContinuousRedstone(double wireNumber) {
        double v = WireValue.sanitize(wireNumber);
        double scaled = switch (mode) {
            case RAW_0_15 -> v;
            case NORMALIZED_0_1 -> v * 15.0;
            case CUSTOM_RANGE -> {
                double span = max - min;
                if (Math.abs(span) <= 1e-12) {
                    yield v >= min ? 15.0 : 0.0;
                }
                yield ((v - min) / span) * 15.0;
            }
        };
        return Math.max(0.0, Math.min(15.0, scaled));
    }

    /**
     * Converts a continuous wire number into an integer 0..15 Redstone strength with hysteresis.
     *
     * <p>When {@code previousStrength} is in {@code [0, 15]} and {@code hysteresisDeadband > 0},
     * the continuous value must move at least {@code 0.5 + hysteresisDeadband} past {@code previousStrength}
     * before stepping to an adjacent integer level.
     */
    public int toRedstoneStrength(double wireNumber, int previousStrength) {
        double continuous = toContinuousRedstone(wireNumber);
        if (previousStrength < 0 || previousStrength > 15 || hysteresisDeadband <= 0.0) {
            return clampInt((int) Math.round(continuous));
        }

        double diff = continuous - previousStrength;
        double threshold = 0.5 + hysteresisDeadband;
        if (Math.abs(diff) < threshold) {
            return previousStrength;
        }
        return clampInt((int) Math.round(continuous));
    }

    private static int clampInt(int value) {
        return Math.max(0, Math.min(15, value));
    }
}
