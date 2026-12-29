package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Locale;
import java.util.Objects;

/**
 * Pure-Java formatting, sanitization, analog bar scaling, and delta-change snapshot engine for
 * low-lag {@code WireScreen} panels.
 *
 * <p>Pre-computes immutable display snapshots strictly on graph updates so client
 * {@code BlockEntityRenderer}s perform zero string formatting or object allocation per frame.
 */
public final class WireScreenLayout {

    public static final int MAX_LABEL_LEN = 20;
    public static final int MAX_LINE_LEN = 32;

    private WireScreenLayout() {}

    public enum ScreenMode {
        SINGLE_VALUE("single", "Single Value"),
        DUAL_VALUE("dual", "Dual Channel"),
        QUAD_TELEMETRY("quad", "Quad Telemetry"),
        ANALOG_BAR("bar", "Analog Gauge");

        private final String serializedName;
        private final String displayName;

        ScreenMode(String serializedName, String displayName) {
            this.serializedName = serializedName;
            this.displayName = displayName;
        }

        public String serializedName() { return serializedName; }
        public String displayName() { return displayName; }

        public ScreenMode next() {
            ScreenMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static ScreenMode byName(String name) {
            if (name == null) return SINGLE_VALUE;
            for (ScreenMode m : values()) {
                if (m.serializedName.equalsIgnoreCase(name)) return m;
            }
            return SINGLE_VALUE;
        }
    }

    public enum PhosphorTheme {
        AMBER("amber", "Brass Amber", 0xFBBF24, 0x92400E),
        GREEN("green", "Phosphor Green", 0x4ADE80, 0x166534),
        CYAN("cyan", "Avionics Cyan", 0x38BDF8, 0x075985),
        WHITE("white", "Crisp White", 0xF1F5F9, 0x475569),
        RED("red", "Alert Red", 0xF87171, 0x991B1B);

        private final String serializedName;
        private final String displayName;
        private final int primaryRgb;
        private final int dimRgb;

        PhosphorTheme(String serializedName, String displayName, int primaryRgb, int dimRgb) {
            this.serializedName = serializedName;
            this.displayName = displayName;
            this.primaryRgb = primaryRgb;
            this.dimRgb = dimRgb;
        }

        public String serializedName() { return serializedName; }
        public String displayName() { return displayName; }
        public int primaryRgb() { return primaryRgb; }
        public int dimRgb() { return dimRgb; }

        public PhosphorTheme next() {
            PhosphorTheme[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static PhosphorTheme byName(String name) {
            if (name == null) return AMBER;
            for (PhosphorTheme t : values()) {
                if (t.serializedName.equalsIgnoreCase(name)) return t;
            }
            return AMBER;
        }
    }

    /**
     * Immutable pre-rendered text & gauge state cached on the screen and synced only on change.
     */
    public record ScreenSnapshot(
            String header,
            String line1,
            String line2,
            String line3,
            String line4,
            double barFraction,
            int accentRgb
    ) {
        public static final ScreenSnapshot EMPTY = new ScreenSnapshot("SCREEN", "0", "", "", "", 0.0, 0xFBBF24);

        public boolean visuallyEquals(ScreenSnapshot other) {
            if (other == null) return false;
            return Objects.equals(header, other.header)
                    && Objects.equals(line1, other.line1)
                    && Objects.equals(line2, other.line2)
                    && Objects.equals(line3, other.line3)
                    && Objects.equals(line4, other.line4)
                    && accentRgb == other.accentRgb
                    && Math.abs(barFraction - other.barFraction) < 0.005;
        }
    }

    /**
     * Computes a compact, sanitized {@link ScreenSnapshot} from the screen's config and live wire inputs.
     */
    public static ScreenSnapshot compute(
            ScreenMode mode,
            PhosphorTheme theme,
            String title,
            String labelA,
            String labelB,
            String labelC,
            String labelD,
            int decimals,
            double barMin,
            double barMax,
            WireValue valA,
            WireValue valB,
            WireValue valC,
            WireValue valD,
            WireValue textInput,
            boolean textConnected,
            boolean colorConnected,
            WireValue colorInput
    ) {
        ScreenMode m = mode == null ? ScreenMode.SINGLE_VALUE : mode;
        PhosphorTheme th = theme == null ? PhosphorTheme.AMBER : theme;
        int dec = Math.max(0, Math.min(4, decimals));

        int accent = colorConnected
                ? ((int) Math.round(colorInput.asNumber()) & 0xFFFFFF)
                : th.primaryRgb();

        String cleanTitle = sanitize(title, MAX_LABEL_LEN);
        String header = cleanTitle.isEmpty() ? m.displayName().toUpperCase(Locale.ROOT) : cleanTitle;

        String fA = formatValue(valA, dec);
        String fB = formatValue(valB, dec);
        String fC = formatValue(valC, dec);
        String fD = formatValue(valD, dec);
        String fText = textConnected ? sanitize(textInput.asString(), MAX_LINE_LEN) : "";

        double barFrac = computeBarFraction(valA.asNumber(), barMin, barMax);

        return switch (m) {
            case SINGLE_VALUE -> {
                String primary = textConnected && !fText.isEmpty() ? fText : fA;
                String sub = sanitize(labelA, MAX_LABEL_LEN);
                yield new ScreenSnapshot(header, primary, sub, "", "", barFrac, accent);
            }
            case DUAL_VALUE -> {
                String l1 = formatLabeled(labelA, "A", textConnected && !fText.isEmpty() ? fText : fA);
                String l2 = formatLabeled(labelB, "B", fB);
                yield new ScreenSnapshot(header, l1, l2, "", "", barFrac, accent);
            }
            case QUAD_TELEMETRY -> {
                String l1 = formatLabeled(labelA, "A", textConnected && !fText.isEmpty() ? fText : fA);
                String l2 = formatLabeled(labelB, "B", fB);
                String l3 = formatLabeled(labelC, "C", fC);
                String l4 = formatLabeled(labelD, "D", fD);
                yield new ScreenSnapshot(header, l1, l2, l3, l4, barFrac, accent);
            }
            case ANALOG_BAR -> {
                String pct = String.format(Locale.ROOT, "%d%%", (int) Math.round(barFrac * 100.0));
                String sub = textConnected && !fText.isEmpty() ? fText : fA;
                yield new ScreenSnapshot(header, sub, pct, sanitize(labelA, MAX_LABEL_LEN), "", barFrac, accent);
            }
        };
    }

    public static double computeBarFraction(double value, double min, double max) {
        if (!Double.isFinite(value) || !Double.isFinite(min) || !Double.isFinite(max)) {
            return 0.0;
        }
        double span = max - min;
        if (Math.abs(span) < 1e-9) {
            return value >= max ? 1.0 : 0.0;
        }
        double frac = (value - min) / span;
        return Math.max(0.0, Math.min(1.0, frac));
    }

    public static String formatValue(WireValue value, int decimals) {
        if (value == null) {
            return "0";
        }
        return switch (value.type()) {
            case NUMBER -> formatNumber(value.asNumber(), decimals);
            case STRING -> sanitize(value.asString(), MAX_LINE_LEN);
            case VECTOR -> {
                Vec3d v = value.asVector();
                String fmt = "%." + Math.min(2, decimals) + "f";
                yield sanitize(String.format(Locale.ROOT, fmt + "," + fmt + "," + fmt, v.x(), v.y(), v.z()), MAX_LINE_LEN);
            }
            case ANY -> sanitize(value.formatCompact(), MAX_LINE_LEN);
        };
    }

    public static String formatNumber(double num, int decimals) {
        if (!Double.isFinite(num)) {
            return "0";
        }
        double clean = Math.abs(num) < 1e-9 ? 0.0 : num;
        if (decimals <= 0) {
            return Long.toString(Math.round(clean));
        }
        return String.format(Locale.ROOT, "%." + Math.min(4, decimals) + "f", clean);
    }

    private static String formatLabeled(String label, String fallbackKey, String value) {
        String key = sanitize(label, 12);
        if (key.isEmpty()) {
            key = fallbackKey;
        }
        return sanitize(key + ": " + value, MAX_LINE_LEN);
    }

    /**
     * Strips control chars and legacy Minecraft section-sign formatting codes, then truncates cleanly.
     */
    public static String sanitize(String raw, int maxLen) {
        if (raw == null || raw.isEmpty() || maxLen <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxLen));
        boolean skipNext = false;
        for (int i = 0; i < raw.length() && sb.length() < maxLen; i++) {
            char c = raw.charAt(i);
            if (skipNext) {
                skipNext = false;
                continue;
            }
            if (c == '\u00A7') {
                skipNext = true;
                continue;
            }
            if (c < 0x20 || c == 0x7F) {
                if (c == '\n' || c == '\t') {
                    sb.append(' ');
                }
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }
}
