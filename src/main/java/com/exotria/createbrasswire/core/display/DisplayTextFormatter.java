package com.exotria.createbrasswire.core.display;

import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Locale;

/**
 * Pure-Java formatter converting a Brasswire {@link WireValue} into a concise line for
 * Create Display Boards, Nixie Tubes, Signs, and Lecterns.
 */
public final class DisplayTextFormatter {

    public enum TemplateMode {
        LABEL_COLON_VALUE("label_colon", "{label}: {value}"),
        LABEL_SPACE_VALUE("label_space", "{label} {value}"),
        VALUE_ONLY("value_only", "{value}");

        private final String serializedName;
        private final String preview;

        TemplateMode(String serializedName, String preview) {
            this.serializedName = serializedName;
            this.preview = preview;
        }

        public String serializedName() {
            return serializedName;
        }

        public String preview() {
            return preview;
        }

        public TemplateMode next() {
            TemplateMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static TemplateMode byName(String name) {
            if (name == null) {
                return LABEL_COLON_VALUE;
            }
            for (TemplateMode m : values()) {
                if (m.serializedName.equalsIgnoreCase(name)) {
                    return m;
                }
            }
            return LABEL_COLON_VALUE;
        }
    }

    private DisplayTextFormatter() {}

    public static String format(WireValue value, String dynamicLabel, String staticPrefix, int decimals, TemplateMode mode) {
        WireValue safeVal = value == null ? WireValue.ZERO : value;
        int dec = Math.max(0, Math.min(4, decimals));
        String valText = formatValue(safeVal, dec);

        String effectiveLabel = (dynamicLabel != null && !dynamicLabel.isBlank())
                ? dynamicLabel.trim()
                : (staticPrefix != null ? staticPrefix.trim() : "");

        TemplateMode m = mode == null ? TemplateMode.LABEL_COLON_VALUE : mode;
        if (effectiveLabel.isEmpty() || m == TemplateMode.VALUE_ONLY) {
            return valText;
        }
        return switch (m) {
            case LABEL_COLON_VALUE -> effectiveLabel + ": " + valText;
            case LABEL_SPACE_VALUE -> effectiveLabel + " " + valText;
            case VALUE_ONLY -> valText;
        };
    }

    private static String formatValue(WireValue val, int decimals) {
        if (val instanceof WireValue.NumberValue(double n)) {
            if (decimals == 0) {
                return Long.toString(Math.round(n));
            }
            return String.format(Locale.ROOT, "%." + decimals + "f", n);
        }
        if (val instanceof WireValue.VectorValue(double x, double y, double z)) {
            String fmt = decimals == 0 ? "%.0f" : "%." + decimals + "f";
            return String.format(Locale.ROOT, "(" + fmt + ", " + fmt + ", " + fmt + ")", x, y, z);
        }
        return val.asString();
    }
}
