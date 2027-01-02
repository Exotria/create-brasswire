package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java data decoders &amp; layout engines for {@code WireScreen} Phase 2 Display Modes:
 * <ol>
 *   <li><b>Event Log / Black-Box Mode</b> ({@code EVENT_LOG}): pure consumer for {@link LogBuffer}.</li>
 *   <li><b>Bargraph / Tank Bank</b> ({@code BARGRAPH_BANK}): up to 8 vertical normalized bars.</li>
 *   <li><b>Primary Flight Display</b> ({@code PRIMARY_FLIGHT}): Artificial Horizon pitch/roll + alt/spd/hdg.</li>
 *   <li><b>Tactical Radar &amp; Declarative Vector Canvas</b> ({@code TACTICAL_RADAR}): up to 32 primitives
 *       ({@code DOT}, {@code BOX}, {@code RING}, {@code LINE}, {@code ARROW}) + moving {@code Vec3} contacts.</li>
 *   <li><b>8×8 Bitmask Pixel Matrix</b> ({@code PIXEL_MATRIX}): 64-pixel LED matrix from 8 row bitmasks or hex/bits.</li>
 *   <li><b>Manual / Book Mode</b> ({@code BOOK_MANUAL}): wired {@code Page} pagination &amp; clean word-wrapping.</li>
 * </ol>
 */
public final class WireScreenPhase2Modes {

    public static final int MAX_VECTOR_PRIMITIVES = 32;
    public static final int MAX_LOG_ROWS = 6;
    public static final int MAX_BARGRAPH_BARS = 8;

    private WireScreenPhase2Modes() {}

    // -------------------------------------------------------------------------
    // 1) Event Log / Black-Box Mode
    // -------------------------------------------------------------------------

    public record EventLogRow(long tick, int severity, String text) {}

    public record EventLogSnapshot(List<EventLogRow> rows) {
        public static final EventLogSnapshot EMPTY = new EventLogSnapshot(List.of());
    }

    public static int toBitmask(boolean[] active) {
        if (active == null) return 0;
        int m = 0;
        for (int i = 0; i < Math.min(31, active.length); i++) {
            if (active[i]) m |= (1 << i);
        }
        return m;
    }

    public static EventLogSnapshot extractEventLog(WireValue[] values, int activeMask) {
        if (values == null) return EventLogSnapshot.EMPTY;
        for (int i = 0; i < values.length; i++) {
            if (((activeMask >> i) & 1) == 0 || values[i] == null) continue;
            if (values[i].type() == PortType.LOG_BUFFER) {
                LogBuffer buf = values[i].asLogBuffer();
                List<LogBuffer.LogEntry> entries = buf.entries();
                List<EventLogRow> rows = new ArrayList<>();
                for (int idx = entries.size() - 1; idx >= 0 && rows.size() < MAX_LOG_ROWS; idx--) {
                    LogBuffer.LogEntry e = entries.get(idx);
                    rows.add(new EventLogRow(e.tick(), e.severity(), e.message()));
                }
                return new EventLogSnapshot(Collections.unmodifiableList(rows));
            }
        }
        // Fallback: split string lines from In_1
        if (values.length > 0 && values[0] != null && !values[0].asString().isBlank()) {
            String[] lines = values[0].asString().split("\\R");
            List<EventLogRow> rows = new ArrayList<>();
            for (int i = Math.max(0, lines.length - MAX_LOG_ROWS); i < lines.length; i++) {
                if (!lines[i].isBlank()) {
                    rows.add(new EventLogRow(i, 0, lines[i].trim()));
                }
            }
            return new EventLogSnapshot(Collections.unmodifiableList(rows));
        }
        return EventLogSnapshot.EMPTY;
    }

    // -------------------------------------------------------------------------
    // 2) Bargraph / Tank Bank
    // -------------------------------------------------------------------------

    public record BarEntry(String label, double rawValue, double normalized) {}

    public record BargraphBankSnapshot(List<BarEntry> bars) {
        public static final BargraphBankSnapshot EMPTY = new BargraphBankSnapshot(List.of());
    }

    public static BargraphBankSnapshot extractBargraphBank(WireValue[] values, int activeMask, String[] labels, double minVal, double maxVal) {
        if (values == null) return BargraphBankSnapshot.EMPTY;
        double span = (Double.isFinite(maxVal - minVal) && Math.abs(maxVal - minVal) > 1e-6) ? (maxVal - minVal) : 100.0;
        List<BarEntry> bars = new ArrayList<>();
        int limit = Math.min(MAX_BARGRAPH_BARS, values.length);
        for (int i = 0; i < limit; i++) {
            if (((activeMask >> i) & 1) == 0 && i >= 4) continue;
            double v = (values[i] != null) ? values[i].asNumber() : 0.0;
            if (!Double.isFinite(v)) v = 0.0;
            // Values already in [0, 1] scale directly if maxVal <= 1.01, else normalize against [minVal, maxVal]
            double norm = (maxVal <= 1.01 && minVal >= -0.01)
                    ? Math.max(0.0, Math.min(1.0, v))
                    : Math.max(0.0, Math.min(1.0, (v - minVal) / span));
            String lbl = (labels != null && i < labels.length && labels[i] != null && !labels[i].isBlank())
                    ? labels[i] : ("B" + (i + 1));
            bars.add(new BarEntry(lbl, v, norm));
        }
        return new BargraphBankSnapshot(Collections.unmodifiableList(bars));
    }

    // -------------------------------------------------------------------------
    // 3) Primary Flight Display (Artificial Horizon)
    // -------------------------------------------------------------------------

    public record FlightDisplaySnapshot(
            double pitchDeg,
            double rollDeg,
            double altitude,
            double speed,
            double headingDeg
    ) {}

    public static FlightDisplaySnapshot extractPrimaryFlightDisplay(WireValue[] values) {
        double pitch = clamp(readNum(values, 0), -90.0, 90.0);
        double roll = clamp(readNum(values, 1), -180.0, 180.0);
        double alt = readNum(values, 2);
        double spd = Math.max(0.0, readNum(values, 3));
        double hdg = ((readNum(values, 4) % 360.0) + 360.0) % 360.0;
        return new FlightDisplaySnapshot(pitch, roll, alt, spd, hdg);
    }

    // -------------------------------------------------------------------------
    // 4) Tactical Radar & Declarative Vector Canvas (up to 32 primitives)
    // -------------------------------------------------------------------------

    public enum PrimitiveKind { DOT, BOX, RING, LINE, ARROW }

    public record VectorPrimitive(
            PrimitiveKind kind,
            double x1, double y1,
            double x2, double y2,
            String label
    ) {}

    public record VectorRadarSnapshot(List<VectorPrimitive> primitives) {
        public static final VectorRadarSnapshot EMPTY = new VectorRadarSnapshot(List.of());
    }

    /**
     * Parses up to 32 declarative vector primitives from an {@code OverlayFeed} string
     * (semicolon- or newline-delimited commands: {@code DOT x y [label]}, {@code BOX x y w h},
     * {@code RING x y r}, {@code LINE x1 y1 x2 y2}, {@code ARROW x y deg}) plus any live
     * {@code Vec3} contact pins on {@code In_1..In_4}. Coordinates are normalized {@code 0..1}.
     */
    public static VectorRadarSnapshot extractTacticalRadar(WireValue[] values, int activeMask, String textFeed) {
        List<VectorPrimitive> out = new ArrayList<>();
        // Tier 2: live Vec3 contact pins
        if (values != null) {
            for (int i = 0; i < Math.min(4, values.length) && out.size() < MAX_VECTOR_PRIMITIVES; i++) {
                if (((activeMask >> i) & 1) == 0 || values[i] == null) continue;
                if (values[i].type() == PortType.VECTOR) {
                    Vec3d v = values[i].asVector();
                    double nx = clamp(0.5 + (v.x() / 128.0), 0.05, 0.95);
                    double ny = clamp(0.5 + (v.z() / 128.0), 0.05, 0.95);
                    out.add(new VectorPrimitive(PrimitiveKind.DOT, nx, ny, 0, 0, "C" + (i + 1)));
                }
            }
        }
        // Tier 3: declarative OverlayFeed string (from Text port or first String input)
        String feed = (textFeed != null && !textFeed.isBlank()) ? textFeed : firstString(values);
        if (feed != null && !feed.isBlank()) {
            String[] cmds = feed.split("[;\\r\\n]+");
            for (String raw : cmds) {
                if (out.size() >= MAX_VECTOR_PRIMITIVES) break;
                String line = raw.trim();
                if (line.isEmpty()) continue;
                String[] tok = line.split("\\s+");
                if (tok.length < 3) continue;
                String op = tok[0].toUpperCase(Locale.ROOT);
                try {
                    switch (op) {
                        case "DOT" -> {
                            double x = clamp01(Double.parseDouble(tok[1]));
                            double y = clamp01(Double.parseDouble(tok[2]));
                            String lbl = tok.length >= 4 ? tok[3] : "";
                            out.add(new VectorPrimitive(PrimitiveKind.DOT, x, y, 0, 0, lbl));
                        }
                        case "RING" -> {
                            double x = clamp01(Double.parseDouble(tok[1]));
                            double y = clamp01(Double.parseDouble(tok[2]));
                            double r = tok.length >= 4 ? clamp(Double.parseDouble(tok[3]), 0.02, 0.5) : 0.1;
                            out.add(new VectorPrimitive(PrimitiveKind.RING, x, y, r, r, ""));
                        }
                        case "BOX" -> {
                            if (tok.length >= 5) {
                                out.add(new VectorPrimitive(PrimitiveKind.BOX,
                                        clamp01(Double.parseDouble(tok[1])),
                                        clamp01(Double.parseDouble(tok[2])),
                                        clamp01(Double.parseDouble(tok[3])),
                                        clamp01(Double.parseDouble(tok[4])), ""));
                            }
                        }
                        case "LINE" -> {
                            if (tok.length >= 5) {
                                out.add(new VectorPrimitive(PrimitiveKind.LINE,
                                        clamp01(Double.parseDouble(tok[1])),
                                        clamp01(Double.parseDouble(tok[2])),
                                        clamp01(Double.parseDouble(tok[3])),
                                        clamp01(Double.parseDouble(tok[4])), ""));
                            }
                        }
                        case "ARROW" -> {
                            double x = clamp01(Double.parseDouble(tok[1]));
                            double y = clamp01(Double.parseDouble(tok[2]));
                            double deg = tok.length >= 4 ? Double.parseDouble(tok[3]) : 0.0;
                            out.add(new VectorPrimitive(PrimitiveKind.ARROW, x, y, deg, 0, ""));
                        }
                        default -> { /* ignore unknown token safely */ }
                    }
                } catch (NumberFormatException ignored) {
                    // Skip malformed coordinate token without crashing
                }
            }
        }
        return new VectorRadarSnapshot(Collections.unmodifiableList(out));
    }

    // -------------------------------------------------------------------------
    // 5) 8x8 Bitmask Pixel Matrix
    // -------------------------------------------------------------------------

    public record PixelMatrixSnapshot(int[] rowMasks) {
        public boolean isLit(int row, int col) {
            if (row < 0 || row >= 8 || col < 0 || col >= 8 || rowMasks == null || row >= rowMasks.length) {
                return false;
            }
            return ((rowMasks[row] >> (7 - col)) & 1) != 0;
        }
    }

    public static PixelMatrixSnapshot extractPixelMatrix8x8(WireValue[] values, String textFeed) {
        int[] rows = new int[8];
        String hexOrBits = (textFeed != null && !textFeed.isBlank()) ? textFeed.trim() : firstString(values);
        if (hexOrBits != null && hexOrBits.length() == 16 && hexOrBits.matches("[0-9a-fA-F]{16}")) {
            for (int r = 0; r < 8; r++) {
                rows[r] = Integer.parseInt(hexOrBits.substring(r * 2, r * 2 + 2), 16) & 0xFF;
            }
            return new PixelMatrixSnapshot(rows);
        }
        if (values != null) {
            for (int r = 0; r < Math.min(8, values.length); r++) {
                if (values[r] != null && values[r].type() == PortType.NUMBER) {
                    rows[r] = ((int) Math.round(values[r].asNumber())) & 0xFF;
                }
            }
        }
        return new PixelMatrixSnapshot(rows);
    }

    // -------------------------------------------------------------------------
    // 6) Manual / Book Mode
    // -------------------------------------------------------------------------

    public record ManualBookSnapshot(int currentPage, int totalPages, List<String> wrappedLines) {
        public static final ManualBookSnapshot EMPTY = new ManualBookSnapshot(1, 1, List.of());
    }

    public static ManualBookSnapshot extractManualBook(String rawText, int requestedPage1Based, int maxCharsPerLine, int maxLines) {
        if (rawText == null || rawText.isBlank()) {
            return ManualBookSnapshot.EMPTY;
        }
        String[] pages = rawText.split("(?:\\f|\\r?\\n---\\r?\\n)");
        int total = Math.max(1, pages.length);
        int page = Math.max(1, Math.min(total, requestedPage1Based <= 0 ? 1 : requestedPage1Based));
        String content = pages[page - 1].trim();
        int width = Math.max(10, maxCharsPerLine);
        int lineCap = Math.max(1, maxLines);

        List<String> lines = new ArrayList<>();
        for (String para : content.split("\\R")) {
            String trimmed = para.trim();
            if (trimmed.isEmpty()) {
                if (lines.size() < lineCap) lines.add("");
                continue;
            }
            String[] words = trimmed.split("\\s+");
            StringBuilder cur = new StringBuilder();
            for (String w : words) {
                if (cur.length() + w.length() + (cur.isEmpty() ? 0 : 1) > width) {
                    if (!cur.isEmpty() && lines.size() < lineCap) {
                        lines.add(cur.toString());
                        cur.setLength(0);
                    }
                }
                if (!cur.isEmpty()) cur.append(' ');
                cur.append(w);
            }
            if (!cur.isEmpty() && lines.size() < lineCap) {
                lines.add(cur.toString());
            }
        }
        return new ManualBookSnapshot(page, total, Collections.unmodifiableList(lines));
    }

    private static double readNum(WireValue[] values, int idx) {
        if (values == null || idx < 0 || idx >= values.length || values[idx] == null) return 0.0;
        double v = values[idx].asNumber();
        return Double.isFinite(v) ? v : 0.0;
    }

    private static String firstString(WireValue[] values) {
        if (values == null) return "";
        for (WireValue v : values) {
            if (v != null && v.type() == PortType.STRING && !v.asString().isBlank()) {
                return v.asString();
            }
        }
        return "";
    }

    private static double clamp(double v, double lo, double hi) {
        if (!Double.isFinite(v)) return lo;
        return Math.max(lo, Math.min(hi, v));
    }

    private static double clamp01(double v) {
        return clamp(v, 0.0, 1.0);
    }
}
