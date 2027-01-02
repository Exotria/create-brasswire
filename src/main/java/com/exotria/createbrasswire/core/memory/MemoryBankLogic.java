package com.exotria.createbrasswire.core.memory;

import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure-Java indexed RAM / ROM storage and Clipboard table codec for the 3x3
 * {@code High-Speed Memory (RAM / ROM Chip)} ({@code chip:memory_bank}).
 *
 * <p>Stores up to {@value #MAX_CAPACITY} typed {@link WireValue} cells sparsely (empty cells
 * take zero bytes), supports {@code ROM} write-lock mode, and round-trips cleanly with plain-text
 * Clipboard / spreadsheet lines ({@code "0: 42.5"}, {@code "1: \"Hello\""}, {@code "2: (1, 2, 3)"}).
 */
public final class MemoryBankLogic {

    public static final int DEFAULT_CAPACITY = 64;
    public static final int MID_CAPACITY = 128;
    public static final int MAX_CAPACITY = 256;

    private MemoryBankLogic() {}

    /** Clamps bank capacity into {@code [1, 256]}. */
    public static int clampCapacity(int cap) {
        return Math.max(1, Math.min(MAX_CAPACITY, cap));
    }

    /** Cycles UI capacity presets {@code 64 -> 128 -> 256 -> 64}. */
    public static int nextCapacityPreset(int current) {
        if (current < MID_CAPACITY) return MID_CAPACITY;
        if (current < MAX_CAPACITY) return MAX_CAPACITY;
        return DEFAULT_CAPACITY;
    }

    /** Clamps a numeric wire address into {@code [0, capacity - 1]}. */
    public static int clampAddress(double rawAddr, int capacity) {
        int cap = clampCapacity(capacity);
        if (!Double.isFinite(rawAddr)) {
            return 0;
        }
        int idx = (int) Math.floor(rawAddr);
        return Math.max(0, Math.min(cap - 1, idx));
    }

    /** Finds the lowest unoccupied address in {@code [0, capacity - 1]}, or {@code -1} if full. */
    public static int findNextFreeAddress(Map<Integer, WireValue> cells, int capacity) {
        int cap = clampCapacity(capacity);
        for (int i = 0; i < cap; i++) {
            if (!cells.containsKey(i)) {
                return i;
            }
        }
        return -1;
    }

    /** Formats a single cell value cleanly for the table editor and clipboard export. */
    public static String formatCellValue(WireValue value) {
        if (value == null) {
            return "0";
        }
        if (value.type() == PortType.NUMBER) {
            double n = value.asNumber();
            if (Math.abs(n - Math.rint(n)) < 1e-6 && Math.abs(n) < 1e12) {
                return Long.toString(Math.round(n));
            }
            return String.format(Locale.ROOT, "%.4f", n).replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        if (value.type() == PortType.VECTOR) {
            Vec3d v = value.asVector();
            return String.format(Locale.ROOT, "(%.3f, %.3f, %.3f)", v.x(), v.y(), v.z());
        }
        if (value.type() == PortType.STRING) {
            String escaped = value.asString().replace("\\", "\\\\").replace("\"", "\\\"");
            return "\"" + escaped + "\"";
        }
        return value.asString();
    }

    /**
     * Parses a user-entered or clipboard cell value into a typed {@link WireValue}:
     * <ul>
     *   <li>{@code "(x, y, z)"} -> {@code Vec3}</li>
     *   <li>{@code "\"text\""} -> {@code String}</li>
     *   <li>Numeric literal -> {@code Number}</li>
     *   <li>Fallback non-empty text -> {@code String}</li>
     * </ul>
     */
    public static WireValue parseCellValue(String raw) {
        if (raw == null) {
            return WireValue.ZERO;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return WireValue.ZERO;
        }
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            String inner = s.substring(1, s.length() - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
            return WireValue.ofString(inner);
        }
        if (s.startsWith("(") && s.endsWith(")")) {
            String[] parts = s.substring(1, s.length() - 1).split(",");
            if (parts.length == 3) {
                try {
                    double x = Double.parseDouble(parts[0].trim());
                    double y = Double.parseDouble(parts[1].trim());
                    double z = Double.parseDouble(parts[2].trim());
                    if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
                        return WireValue.ofVector(new Vec3d(x, y, z));
                    }
                } catch (NumberFormatException ignored) {
                    // fall through to String
                }
            }
        }
        try {
            double num = Double.parseDouble(s);
            if (Double.isFinite(num)) {
                return WireValue.ofNumber(num);
            }
        } catch (NumberFormatException ignored) {
            // fall through to String
        }
        return WireValue.ofString(s);
    }

    /** Serializes non-empty cells sorted by address into clipboard-friendly {@code "addr: value"} lines. */
    public static String formatClipboardTable(Map<Integer, WireValue> cells, int capacity) {
        int cap = clampCapacity(capacity);
        TreeMap<Integer, WireValue> sorted = new TreeMap<>();
        if (cells != null) {
            for (Map.Entry<Integer, WireValue> e : cells.entrySet()) {
                int idx = e.getKey();
                if (idx >= 0 && idx < cap && e.getValue() != null) {
                    sorted.put(idx, e.getValue());
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, WireValue> e : sorted.entrySet()) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(e.getKey()).append(": ").append(formatCellValue(e.getValue()));
        }
        return sb.toString();
    }

    /**
     * Parses clipboard / table text into a sparse {@code Map<Integer, WireValue>}.
     * Accepts {@code "addr: value"} lines, {@code "addr=value"} lines, or bare sequential values
     * (auto-numbered from 0 when no index prefix is present).
     */
    public static Map<Integer, WireValue> parseClipboardTable(String text, int capacity) {
        int cap = clampCapacity(capacity);
        Map<Integer, WireValue> result = new TreeMap<>();
        if (text == null || text.isBlank()) {
            return result;
        }
        int autoIdx = 0;
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int sep = trimmed.indexOf(':');
            if (sep < 0) {
                sep = trimmed.indexOf('=');
            }
            int idx = -1;
            String valStr = trimmed;
            if (sep > 0) {
                String prefix = trimmed.substring(0, sep).trim();
                try {
                    idx = Integer.parseInt(prefix);
                    valStr = trimmed.substring(sep + 1).trim();
                } catch (NumberFormatException ignored) {
                    idx = -1;
                }
            }
            if (idx < 0) {
                idx = autoIdx++;
            } else {
                autoIdx = idx + 1;
            }
            if (idx >= 0 && idx < cap && !valStr.isEmpty()) {
                result.put(idx, parseCellValue(valStr));
            }
        }
        return result;
    }
}
