package com.exotria.createbrasswire.core.foreign;

import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Pure-Java path parsing, rate-limit clamping, inventory math, and field filtering helpers for
 * the Tier 3 Universal Block / NBT / ItemStack Reader Chip ({@code WireBlockReader}).
 */
public final class BlockReaderLogic {

    public static final int FIELD_COUNT = 4;
    public static final int DEFAULT_POLL_INTERVAL_TICKS = 4; // 5 Hz
    public static final int MIN_POLL_INTERVAL_TICKS = 4;     // Hard TPS cap: <= 5 Hz
    public static final int MAX_POLL_INTERVAL_TICKS = 40;    // 0.5 Hz
    public static final int MAX_PATH_LENGTH = 128;
    public static final int MAX_PATH_DEPTH = 8;
    public static final int MAX_DISCOVERED_FIELDS = 128;
    public static final int MAX_PREVIEW_LENGTH = 48;
    public static final int MAX_NBT_WALK_DEPTH = 4;
    public static final int MAX_LIST_ELEMENTS_WALKED = 8;

    public static final String PREFIX_STATE = "state:";
    public static final String PREFIX_NBT = "nbt:";

    public sealed interface PathSegment permits FieldSegment, IndexSegment, LengthSegment {}

    public record FieldSegment(String name) implements PathSegment {}

    public record IndexSegment(int index) implements PathSegment {}

    public record LengthSegment() implements PathSegment {}

    public record DiscoveredField(String path, String valuePreview, boolean numeric) {
        public DiscoveredField {
            path = WireValue.truncateString(Objects.requireNonNullElse(path, "").trim(), MAX_PATH_LENGTH);
            valuePreview = WireValue.truncateString(Objects.requireNonNullElse(valuePreview, ""), MAX_PREVIEW_LENGTH);
        }
    }

    private BlockReaderLogic() {}

    public static String fieldPortId(int index) {
        return switch (index) {
            case 0 -> "FieldA";
            case 1 -> "FieldB";
            case 2 -> "FieldC";
            default -> "FieldD";
        };
    }

    public static int clampPollInterval(int ticks) {
        if (ticks <= 0) {
            return DEFAULT_POLL_INTERVAL_TICKS;
        }
        return Math.max(MIN_POLL_INTERVAL_TICKS, Math.min(MAX_POLL_INTERVAL_TICKS, ticks));
    }

    /** Cycles through standard TPS-safe polling presets: {@code 4 (5 Hz) -> 10 (2 Hz) -> 20 (1 Hz) -> 4}. */
    public static int nextPollPreset(int currentTicks) {
        int safe = clampPollInterval(currentTicks);
        if (safe <= 4) {
            return 10;
        }
        if (safe <= 10) {
            return 20;
        }
        return 4;
    }

    public static String sanitizeFieldPath(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = WireValue.truncateString(raw.trim(), MAX_PATH_LENGTH);
        if (trimmed.isEmpty()) {
            return "";
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith(PREFIX_STATE)) {
            String body = trimmed.substring(PREFIX_STATE.length()).trim();
            return body.isEmpty() ? "" : WireValue.truncateString(PREFIX_STATE + body, MAX_PATH_LENGTH);
        }
        if (lower.startsWith(PREFIX_NBT)) {
            String body = trimmed.substring(PREFIX_NBT.length()).trim();
            return body.isEmpty() ? "" : WireValue.truncateString(PREFIX_NBT + body, MAX_PATH_LENGTH);
        }
        return WireValue.truncateString(PREFIX_NBT + trimmed, MAX_PATH_LENGTH);
    }

    public static boolean isStatePath(String path) {
        return path != null && path.toLowerCase(Locale.ROOT).startsWith(PREFIX_STATE);
    }

    public static boolean isNbtPath(String path) {
        return path != null && path.toLowerCase(Locale.ROOT).startsWith(PREFIX_NBT);
    }

    /** Returns true only when at least one configured path requires full BlockEntity NBT serialization. */
    public static boolean anyNbtPathConfigured(List<String> paths) {
        if (paths == null || paths.isEmpty()) {
            return false;
        }
        for (String path : paths) {
            if (isNbtPath(path) && !stripPrefix(path).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public static String stripPrefix(String path) {
        if (path == null) {
            return "";
        }
        String trimmed = path.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith(PREFIX_STATE)) {
            return trimmed.substring(PREFIX_STATE.length()).trim();
        }
        if (lower.startsWith(PREFIX_NBT)) {
            return trimmed.substring(PREFIX_NBT.length()).trim();
        }
        return trimmed;
    }

    /**
     * Parses dot-separated field names, {@code [index]} list selectors, and {@code .length}
     * synthetic size segments into a bounded list of {@link PathSegment}s.
     */
    public static List<PathSegment> parseNbtPath(String nbtPath) {
        String body = stripPrefix(nbtPath);
        if (body.isEmpty()) {
            return List.of();
        }
        List<PathSegment> segments = new ArrayList<>();
        int i = 0;
        int len = body.length();
        while (i < len && segments.size() < MAX_PATH_DEPTH) {
            char c = body.charAt(i);
            if (c == '.') {
                i++;
                continue;
            }
            if (c == '[') {
                int close = body.indexOf(']', i + 1);
                if (close <= i + 1) {
                    return List.of(); // Malformed bracket
                }
                String numStr = body.substring(i + 1, close).trim();
                int idx;
                try {
                    idx = Integer.parseInt(numStr);
                } catch (NumberFormatException ignored) {
                    return List.of();
                }
                if (idx < 0) {
                    return List.of();
                }
                segments.add(new IndexSegment(idx));
                i = close + 1;
                continue;
            }
            int start = i;
            while (i < len && body.charAt(i) != '.' && body.charAt(i) != '[') {
                i++;
            }
            String token = body.substring(start, i).trim();
            if (token.isEmpty()) {
                continue;
            }
            if ("length".equalsIgnoreCase(token)) {
                segments.add(new LengthSegment());
            } else {
                segments.add(new FieldSegment(token));
            }
        }
        return segments.isEmpty() ? List.of() : List.copyOf(segments);
    }

    public static int clampSlotIndex(double rawSlot, int slotCount) {
        if (slotCount <= 0) {
            return -1;
        }
        double clean = WireValue.sanitize(rawSlot);
        int idx = (int) Math.floor(clean);
        return Math.max(0, Math.min(slotCount - 1, idx));
    }

    public static double computeDurabilityRatio(boolean empty, int maxDamage, int damage) {
        if (empty) {
            return 0.0;
        }
        if (maxDamage <= 0) {
            return 1.0;
        }
        return Math.max(0.0, Math.min(1.0, (double) (maxDamage - damage) / maxDamage));
    }

    public static WireValue parseStatePropertyValue(String rawValue) {
        if (rawValue == null) {
            return WireValue.ZERO;
        }
        String trimmed = rawValue.trim();
        if (trimmed.isEmpty()) {
            return WireValue.EMPTY_STRING;
        }
        if ("true".equalsIgnoreCase(trimmed)) {
            return WireValue.ONE;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return WireValue.ZERO;
        }
        try {
            double num = Double.parseDouble(trimmed);
            if (Double.isFinite(num)) {
                return WireValue.ofNumber(num);
            }
        } catch (NumberFormatException ignored) {
            // Fall through to string value
        }
        return WireValue.ofString(trimmed);
    }

    public static List<DiscoveredField> filterFields(List<DiscoveredField> fields, String query) {
        if (fields == null || fields.isEmpty()) {
            return List.of();
        }
        if (query == null || query.isBlank()) {
            return fields;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<DiscoveredField> matches = new ArrayList<>();
        for (DiscoveredField field : fields) {
            if (field == null) {
                continue;
            }
            if (field.path().toLowerCase(Locale.ROOT).contains(q)
                    || field.valuePreview().toLowerCase(Locale.ROOT).contains(q)) {
                matches.add(field);
            }
        }
        return List.copyOf(matches);
    }
}
