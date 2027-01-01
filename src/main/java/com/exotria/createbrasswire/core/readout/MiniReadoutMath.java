package com.exotria.createbrasswire.core.readout;

import java.util.Arrays;
import java.util.Locale;

/**
 * Pure-Java formatting, scaling, quantization, sparkline buffer, annunciator state machine,
 * and chime parameter math shared by the 3x3 mini-readout and annunciator modules.
 */
public final class MiniReadoutMath {

    public static final int BARGRAPH_SEGMENTS = 8;
    public static final int DIAL_QUANT_STEPS = 48;
    public static final int SCOPE_SAMPLES = 16;
    public static final int ANNUNCIATOR_HALF_PERIOD_TICKS = 10;
    public static final int CHIME_PULSE_TICKS = 6;
    public static final int CHIME_COOLDOWN_TICKS = 4;

    public static final int DEFAULT_DIGITS_RGB = 0xF59E0B;
    public static final int DEFAULT_DIAL_RGB = 0xFBBF24;
    public static final int DEFAULT_SCOPE_RGB = 0x34D399;
    public static final int DEFAULT_ANNUNCIATOR_RGB = 0xF59E0B;

    private MiniReadoutMath() {}

    /**
     * Formats any double into a crisp <=3-character readout string suited for a 4x4px chip face.
     * Handles negatives, decimals (e.g. {@code 1.2}), k/M suffixes (e.g. {@code 12k}, {@code 2M}),
     * and non-finite inputs ({@code ERR}, {@code +HI}, {@code -LO}).
     */
    public static String formatMini3Digit(double value) {
        if (Double.isNaN(value)) {
            return "ERR";
        }
        if (Double.isInfinite(value)) {
            return value > 0 ? "+HI" : "-LO";
        }
        // Normalize -0.0 to 0.0
        if (Math.abs(value) < 0.005) {
            return "0";
        }
        boolean neg = value < 0.0;
        double abs = Math.abs(value);

        if (neg) {
            if (abs < 9.95) {
                int rounded = (int) Math.round(abs);
                if (rounded == 0) {
                    return "0";
                }
                return "-" + rounded;
            }
            if (abs < 99.5) {
                return "-" + (int) Math.round(abs);
            }
            if (abs < 950.0) {
                return "-1k";
            }
            if (abs < 9950.0) {
                return "-" + Math.max(1, (int) Math.round(abs / 1000.0)) + "k";
            }
            return "-LO";
        }

        if (abs < 9.95) {
            double oneDec = Math.round(abs * 10.0) / 10.0;
            if (Math.abs(oneDec - Math.rint(oneDec)) < 1e-6) {
                return String.valueOf((int) Math.rint(oneDec));
            }
            if (oneDec >= 10.0) {
                return "10";
            }
            return String.format(Locale.ROOT, "%.1f", oneDec);
        }
        if (abs < 999.5) {
            return String.valueOf((int) Math.round(abs));
        }
        if (abs < 99500.0) {
            int k = Math.max(1, (int) Math.round(abs / 1000.0));
            return k + "k";
        }
        if (abs < 995000.0) {
            return "99k";
        }
        if (abs < 99500000.0) {
            int m = Math.max(1, (int) Math.round(abs / 1_000_000.0));
            return m + "M";
        }
        return "+HI";
    }

    /** Sanitizes a configured {@code [min, max]} range against NaN/Inf/inverted bounds. */
    public static double[] sanitizeRange(double min, double max) {
        double lo = Double.isFinite(min) ? min : 0.0;
        double hi = Double.isFinite(max) ? max : 100.0;
        if (hi < lo) {
            double tmp = lo;
            lo = hi;
            hi = tmp;
        }
        if (Math.abs(hi - lo) < 1e-9) {
            hi = lo + 1.0;
        }
        return new double[]{lo, hi};
    }

    /** Normalizes {@code value} within {@code [min, max]} and clamps cleanly to {@code [0, 1]}. */
    public static double normalize01(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return value == Double.POSITIVE_INFINITY ? 1.0 : 0.0;
        }
        double[] r = sanitizeRange(min, max);
        double t = (value - r[0]) / (r[1] - r[0]);
        if (t < 0.0) return 0.0;
        if (t > 1.0) return 1.0;
        return t;
    }

    /** Maps normalized {@code [0, 1]} dial fraction onto a classic 270° arc ({@code -135°..+135°}). */
    public static float dialAngleDeg(double norm01) {
        double clamped = Math.max(0.0, Math.min(1.0, norm01));
        return (float) (-135.0 + clamped * 270.0);
    }

    /** Quantizes normalized {@code [0, 1]} into {@code 0..DIAL_QUANT_STEPS} for low-churn client sync. */
    public static int quantizeDialStep(double norm01) {
        double clamped = Math.max(0.0, Math.min(1.0, norm01));
        return (int) Math.round(clamped * DIAL_QUANT_STEPS);
    }

    /** Converts normalized {@code [0, 1]} into {@code 0..BARGRAPH_SEGMENTS} lit meter segments. */
    public static int bargraphSegments(double norm01) {
        double clamped = Math.max(0.0, Math.min(1.0, norm01));
        if (clamped <= 0.001) {
            return 0;
        }
        int seg = (int) Math.round(clamped * BARGRAPH_SEGMENTS);
        if (seg == 0 && clamped > 0.01) {
            return 1;
        }
        return Math.max(0, Math.min(BARGRAPH_SEGMENTS, seg));
    }

    /** Classic emerald -> amber -> crimson ramp for untinted bargraph segments {@code 0..7}. */
    public static int bargraphSegmentColor(int segIndex, int totalSegments) {
        int total = Math.max(1, totalSegments);
        double frac = (segIndex + 1.0) / total;
        if (frac <= 0.625) {
            return 0x22C55E; // emerald
        }
        if (frac <= 0.875) {
            return 0xF59E0B; // amber
        }
        return 0xEF4444; // crimson
    }

    public static byte encodeScopeSample(double norm01) {
        double clamped = Math.max(0.0, Math.min(1.0, Double.isFinite(norm01) ? norm01 : 0.0));
        return (byte) Math.round(clamped * 100.0);
    }

    public static float decodeScopeSample(byte encoded) {
        int v = Math.max(0, Math.min(100, encoded));
        return v / 100.0f;
    }

    /**
     * Bounded 16-sample rolling buffer stored as quantized {@code 0..100} bytes for compact
     * client-synced sparklines (max 16 bytes on the wire).
     */
    public static final class ScopeBuffer {
        private final byte[] samples = new byte[SCOPE_SAMPLES];
        private int count = 0;

        public void push(double norm01) {
            byte b = encodeScopeSample(norm01);
            if (count < SCOPE_SAMPLES) {
                samples[count++] = b;
            } else {
                System.arraycopy(samples, 1, samples, 0, SCOPE_SAMPLES - 1);
                samples[SCOPE_SAMPLES - 1] = b;
            }
        }

        public int count() {
            return count;
        }

        public byte[] snapshotBytes() {
            return Arrays.copyOf(samples, count);
        }

        public void loadBytes(byte[] raw) {
            if (raw == null || raw.length == 0) {
                count = 0;
                Arrays.fill(samples, (byte) 0);
                return;
            }
            int len = Math.min(raw.length, SCOPE_SAMPLES);
            int offset = raw.length - len;
            for (int i = 0; i < len; i++) {
                samples[i] = (byte) Math.max(0, Math.min(100, raw[offset + i]));
            }
            count = len;
        }

        public boolean differsFrom(byte[] other) {
            if (other == null || other.length != count) {
                return true;
            }
            for (int i = 0; i < count; i++) {
                if (samples[i] != other[i]) {
                    return true;
                }
            }
            return false;
        }

        public void clear() {
            count = 0;
            Arrays.fill(samples, (byte) 0);
        }
    }

    public enum AnnunciatorState {
        OFF,
        STEADY,
        FLASHING
    }

    /** Evaluates cockpit annunciator warning state with Ack latch semantics. */
    public static AnnunciatorState evaluateAnnunciatorState(boolean active, boolean flash, boolean acked) {
        if (!active) {
            return AnnunciatorState.OFF;
        }
        if (flash && !acked) {
            return AnnunciatorState.FLASHING;
        }
        return AnnunciatorState.STEADY;
    }

    /** Built-in sound profiles for the 3x3 Brass Annunciator Chime. */
    public enum ChimeStyle {
        CHIME(0, "chime"),
        BELL(1, "bell"),
        ALERT(2, "alert"),
        PING(3, "ping");

        private final int id;
        private final String label;

        ChimeStyle(int id, String label) {
            this.id = id;
            this.label = label;
        }

        public int id() {
            return id;
        }

        public String label() {
            return label;
        }

        public static ChimeStyle fromNumber(double v) {
            if (!Double.isFinite(v)) {
                return CHIME;
            }
            int idx = (int) Math.round(v);
            return switch (idx) {
                case 1 -> BELL;
                case 2 -> ALERT;
                case 3 -> PING;
                default -> CHIME;
            };
        }
    }

    public static float clampPitch(double v) {
        if (!Double.isFinite(v)) {
            return 1.0f;
        }
        return (float) Math.max(0.5, Math.min(2.0, v));
    }

    public static float clampVolume(double v) {
        if (!Double.isFinite(v)) {
            return 0.7f;
        }
        return (float) Math.max(0.0, Math.min(1.5, v));
    }
}
