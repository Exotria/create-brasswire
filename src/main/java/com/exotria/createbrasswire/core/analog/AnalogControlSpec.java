package com.exotria.createbrasswire.core.analog;

import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Pure-Java configuration model shared by all direct-drag analog inputs
 * (3x3 micro-sliders, micro-levers, rotary selectors, and full-block cockpit controls).
 */
public record AnalogControlSpec(
        double min,
        double max,
        double step,
        double defaultValue,
        boolean centerDetent,
        ControlStyle style,
        DragAxis dragAxis,
        String label
) {
    private static final double DEGENERATE_EPSILON = 1e-12;

    public enum ControlStyle {
        SLIDER("slider"),
        LEVER("lever"),
        ROTARY_SELECTOR("rotary_selector");

        private final String serializedName;

        ControlStyle(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public DragAxis defaultDragAxis() {
            return switch (this) {
                case SLIDER, LEVER -> DragAxis.VERTICAL;
                case ROTARY_SELECTOR -> DragAxis.ANGULAR;
            };
        }

        public static ControlStyle byName(String name) {
            if (name == null || name.isBlank()) {
                return SLIDER;
            }
            for (ControlStyle style : values()) {
                if (style.serializedName.equalsIgnoreCase(name.trim())) {
                    return style;
                }
            }
            return SLIDER;
        }
    }

    public enum DragAxis {
        VERTICAL("vertical"),
        HORIZONTAL("horizontal"),
        ANGULAR("angular");

        private final String serializedName;

        DragAxis(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static DragAxis byName(String name) {
            if (name == null || name.isBlank()) {
                return VERTICAL;
            }
            for (DragAxis axis : values()) {
                if (axis.serializedName.equalsIgnoreCase(name.trim())) {
                    return axis;
                }
            }
            return VERTICAL;
        }
    }

    public AnalogControlSpec {
        min = WireValue.sanitize(min);
        max = WireValue.sanitize(max);
        if (min > max) {
            double tmp = min;
            min = max;
            max = tmp;
        }
        step = Math.max(0.0, WireValue.sanitize(step));
        style = style == null ? ControlStyle.SLIDER : style;
        dragAxis = dragAxis == null ? style.defaultDragAxis() : dragAxis;
        label = ModuleConfigPolicy.sanitizeLabel(label);

        double sanitizedDefault = WireValue.sanitize(defaultValue);
        defaultValue = quantizeInternal(sanitizedDefault, min, max, step);
    }

    public static AnalogControlSpec defaultSlider() {
        return new AnalogControlSpec(0.0, 1.0, 0.0, 0.0, false, ControlStyle.SLIDER, DragAxis.VERTICAL, "");
    }

    public static AnalogControlSpec defaultLever() {
        return new AnalogControlSpec(0.0, 1.0, 0.0, 0.0, false, ControlStyle.LEVER, DragAxis.VERTICAL, "");
    }

    public static AnalogControlSpec defaultRotary(int positions) {
        int count = Math.max(2, positions);
        return new AnalogControlSpec(
                0.0,
                count - 1.0,
                1.0,
                0.0,
                false,
                ControlStyle.ROTARY_SELECTOR,
                DragAxis.ANGULAR,
                ""
        );
    }

    public double span() {
        return max - min;
    }

    public boolean isDegenerate() {
        return span() <= DEGENERATE_EPSILON;
    }

    public double midpoint() {
        return normalizeZero(min + span() * 0.5);
    }

    public double clamp(double value) {
        double sanitized = WireValue.sanitize(value);
        return normalizeZero(Math.max(min, Math.min(max, sanitized)));
    }

    public double quantize(double value) {
        return quantizeInternal(WireValue.sanitize(value), min, max, step);
    }

    public double toNormalized(double value) {
        if (isDegenerate()) {
            return 0.0;
        }
        double clamped = clamp(value);
        double norm = (clamped - min) / span();
        return normalizeZero(Math.max(0.0, Math.min(1.0, norm)));
    }

    public double fromNormalized(double normalized) {
        double n = WireValue.sanitize(normalized);
        double clamped = Math.max(0.0, Math.min(1.0, n));
        if (isDegenerate()) {
            return normalizeZero(min);
        }
        return normalizeZero(min + clamped * span());
    }

    public int stepCount() {
        if (step <= 0.0 || isDegenerate()) {
            return 0;
        }
        return Math.max(1, (int) Math.round(span() / step));
    }

    /** Returns an updated spec preserving hardware-intrinsic {@code style} and {@code dragAxis}. */
    public AnalogControlSpec withUserConfig(
            double newMin,
            double newMax,
            double newStep,
            double newDefaultValue,
            boolean newCenterDetent,
            String newLabel
    ) {
        return new AnalogControlSpec(
                newMin,
                newMax,
                newStep,
                newDefaultValue,
                newCenterDetent,
                this.style,
                this.dragAxis,
                newLabel
        );
    }

    /** Formats a value compactly for HUD gauges and config previews, omitting trailing {@code .0}. */
    public String formatValue(double value) {
        double q = quantize(value);
        if (Math.abs(q - Math.rint(q)) < 1e-9) {
            return Long.toString(Math.round(q));
        }
        int decimals = (step > 0.0 && step < 1.0)
                ? Math.min(4, Math.max(2, countDecimals(step)))
                : 2;
        BigDecimal bd = BigDecimal.valueOf(q).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros();
        String text = bd.toPlainString();
        return "-0".equals(text) ? "0" : text;
    }

    private static double quantizeInternal(double sanitizedValue, double min, double max, double step) {
        double clamped = Math.max(min, Math.min(max, sanitizedValue));
        double span = max - min;
        if (span <= DEGENERATE_EPSILON) {
            return normalizeZero(min);
        }
        if (step <= 0.0) {
            return normalizeZero(clamped);
        }
        double steps = Math.round((clamped - min) / step);
        double snapped = min + steps * step;
        snapped = trimStepNoise(snapped, step);
        return normalizeZero(Math.max(min, Math.min(max, snapped)));
    }

    private static double trimStepNoise(double value, double step) {
        int decimals = Math.min(8, Math.max(0, countDecimals(step) + 1));
        if (decimals == 0) {
            return Math.rint(value);
        }
        return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).doubleValue();
    }

    private static int countDecimals(double value) {
        BigDecimal bd = BigDecimal.valueOf(value).stripTrailingZeros();
        return Math.max(0, bd.scale());
    }

    private static double normalizeZero(double value) {
        return value == 0.0 ? 0.0 : value;
    }
}
