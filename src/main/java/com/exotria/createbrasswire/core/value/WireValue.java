package com.exotria.createbrasswire.core.value;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Strongly typed, immutable signal payload passed across Create: Brasswire ports.
 */
public sealed interface WireValue permits
        WireValue.NumberValue,
        WireValue.StringValue,
        WireValue.VectorValue,
        WireValue.TargetValue,
        WireValue.ItemFilterValue,
        WireValue.LogBufferValue {

    int DEFAULT_MAX_STRING_LENGTH = 1024;

    NumberValue ZERO = new NumberValue(0.0);
    NumberValue ONE = new NumberValue(1.0);
    StringValue EMPTY_STRING = new StringValue("");
    VectorValue ZERO_VECTOR = new VectorValue(0.0, 0.0, 0.0);
    TargetValue EMPTY_TARGET = new TargetValue(TargetRef.EMPTY);
    ItemFilterValue EMPTY_ITEM_FILTER = new ItemFilterValue(MatchSpec.EMPTY);
    LogBufferValue EMPTY_LOG_BUFFER = new LogBufferValue(LogBuffer.EMPTY);

    PortType type();

    boolean asBoolean();

    double asNumber();

    String asString();

    Vec3d asVector();

    default TargetRef asTarget() {
        return TargetRef.EMPTY;
    }

    default MatchSpec asItemFilter() {
        return MatchSpec.EMPTY;
    }

    default LogBuffer asLogBuffer() {
        return LogBuffer.EMPTY;
    }

    String formatCompact();

    static double sanitize(double value) {
        if (Double.isNaN(value) || !Double.isFinite(value)) {
            return 0.0;
        }
        // Normalize -0.0 to +0.0 for deterministic equality and formatting
        return value == 0.0 ? 0.0 : value;
    }

    static String truncateString(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        int cap = Math.max(0, maxLength);
        return value.length() > cap ? value.substring(0, cap) : value;
    }

    static NumberValue ofNumber(double value) {
        double s = sanitize(value);
        if (s == 0.0) {
            return ZERO;
        }
        if (s == 1.0) {
            return ONE;
        }
        return new NumberValue(s);
    }

    static NumberValue ofBoolean(boolean flag) {
        return flag ? ONE : ZERO;
    }

    static StringValue ofString(String value) {
        return ofString(value, DEFAULT_MAX_STRING_LENGTH);
    }

    static StringValue ofString(String value, int maxLength) {
        String truncated = truncateString(value, maxLength);
        return truncated.isEmpty() ? EMPTY_STRING : new StringValue(truncated);
    }

    static VectorValue ofVector(double x, double y, double z) {
        double sx = sanitize(x);
        double sy = sanitize(y);
        double sz = sanitize(z);
        if (sx == 0.0 && sy == 0.0 && sz == 0.0) {
            return ZERO_VECTOR;
        }
        return new VectorValue(sx, sy, sz);
    }

    static VectorValue ofVector(Vec3d vec) {
        return vec == null ? ZERO_VECTOR : ofVector(vec.x(), vec.y(), vec.z());
    }

    static TargetValue ofTarget(TargetRef ref) {
        return (ref == null || !ref.isValid()) ? EMPTY_TARGET : new TargetValue(ref);
    }

    static ItemFilterValue ofItemFilter(MatchSpec spec) {
        return (spec == null || spec.isEmpty()) ? EMPTY_ITEM_FILTER : new ItemFilterValue(spec);
    }

    static LogBufferValue ofLogBuffer(LogBuffer buffer) {
        return (buffer == null || buffer.isEmpty()) ? EMPTY_LOG_BUFFER : new LogBufferValue(buffer);
    }

    static String formatNumberCompact(double value) {
        double s = sanitize(value);
        if (s == 0.0) {
            return "0";
        }
        if (Math.abs(s) >= 1e9 || Math.abs(s) < 1e-4) {
            return String.format(java.util.Locale.ROOT, "%.4g", s);
        }
        BigDecimal bd = BigDecimal.valueOf(s).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros();
        if (bd.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        return bd.toPlainString();
    }

    record NumberValue(double value) implements WireValue {
        public NumberValue {
            value = sanitize(value);
        }

        @Override
        public PortType type() {
            return PortType.NUMBER;
        }

        @Override
        public boolean asBoolean() {
            return value != 0.0;
        }

        @Override
        public double asNumber() {
            return value;
        }

        @Override
        public String asString() {
            return formatCompact();
        }

        @Override
        public Vec3d asVector() {
            return new Vec3d(value, value, value);
        }

        @Override
        public String formatCompact() {
            return formatNumberCompact(value);
        }
    }

    record StringValue(String value) implements WireValue {
        public StringValue {
            value = truncateString(Objects.requireNonNullElse(value, ""), DEFAULT_MAX_STRING_LENGTH);
        }

        @Override
        public PortType type() {
            return PortType.STRING;
        }

        @Override
        public boolean asBoolean() {
            return !value.isEmpty();
        }

        @Override
        public double asNumber() {
            String trimmed = value.trim();
            if (trimmed.isEmpty()) {
                return 0.0;
            }
            try {
                return sanitize(Double.parseDouble(trimmed));
            } catch (NumberFormatException ignored) {
                return 0.0;
            }
        }

        @Override
        public String asString() {
            return value;
        }

        @Override
        public Vec3d asVector() {
            return Vec3d.ZERO;
        }

        @Override
        public String formatCompact() {
            return value.length() > 32 ? value.substring(0, 29) + "..." : value;
        }
    }

    record VectorValue(double x, double y, double z) implements WireValue {
        public VectorValue {
            x = sanitize(x);
            y = sanitize(y);
            z = sanitize(z);
        }

        @Override
        public PortType type() {
            return PortType.VECTOR;
        }

        @Override
        public boolean asBoolean() {
            return (x * x + y * y + z * z) != 0.0;
        }

        @Override
        public double asNumber() {
            return Math.sqrt(x * x + y * y + z * z);
        }

        @Override
        public String asString() {
            return formatCompact();
        }

        @Override
        public Vec3d asVector() {
            return new Vec3d(x, y, z);
        }

        @Override
        public String formatCompact() {
            return "(" + formatNumberCompact(x) + ", " + formatNumberCompact(y) + ", " + formatNumberCompact(z) + ")";
        }
    }

    record TargetValue(TargetRef ref) implements WireValue {
        public TargetValue {
            ref = ref == null ? TargetRef.EMPTY : ref;
        }

        @Override
        public PortType type() {
            return PortType.TARGET;
        }

        @Override
        public boolean asBoolean() {
            return ref.isValid();
        }

        @Override
        public double asNumber() {
            return ref.isValid() ? 1.0 : 0.0;
        }

        @Override
        public String asString() {
            return ref.formatCompact();
        }

        @Override
        public Vec3d asVector() {
            if (ref.kind() == TargetRef.Kind.BLOCK && ref.blockPos() != null) {
                return new Vec3d(ref.blockPos().x(), ref.blockPos().y(), ref.blockPos().z());
            }
            return Vec3d.ZERO;
        }

        @Override
        public TargetRef asTarget() {
            return ref;
        }

        @Override
        public String formatCompact() {
            return ref.formatCompact();
        }
    }

    record ItemFilterValue(MatchSpec spec) implements WireValue {
        public ItemFilterValue {
            spec = spec == null ? MatchSpec.EMPTY : spec;
        }

        @Override
        public PortType type() {
            return PortType.ITEM_FILTER;
        }

        @Override
        public boolean asBoolean() {
            return !spec.isEmpty();
        }

        @Override
        public double asNumber() {
            if (spec.isEmpty()) {
                return 0.0;
            }
            return spec.count() > 0 ? spec.count() : 1.0;
        }

        @Override
        public String asString() {
            return spec.toSpecString();
        }

        @Override
        public Vec3d asVector() {
            return Vec3d.ZERO;
        }

        @Override
        public MatchSpec asItemFilter() {
            return spec;
        }

        @Override
        public String formatCompact() {
            return spec.formatCompact();
        }
    }

    record LogBufferValue(LogBuffer buffer) implements WireValue {
        public LogBufferValue {
            buffer = buffer == null ? LogBuffer.EMPTY : buffer;
        }

        @Override
        public PortType type() {
            return PortType.LOG_BUFFER;
        }

        @Override
        public boolean asBoolean() {
            return !buffer.isEmpty();
        }

        @Override
        public double asNumber() {
            return buffer.size();
        }

        @Override
        public String asString() {
            return buffer.latestMessage();
        }

        @Override
        public Vec3d asVector() {
            return Vec3d.ZERO;
        }

        @Override
        public LogBuffer asLogBuffer() {
            return buffer;
        }

        @Override
        public String formatCompact() {
            return buffer.formatCompact();
        }
    }
}
