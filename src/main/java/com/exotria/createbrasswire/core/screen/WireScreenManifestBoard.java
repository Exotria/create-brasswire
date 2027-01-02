package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.logistics.CompiledManifestData;
import com.exotria.createbrasswire.core.logistics.ManifestLogic;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Pure-Java data model, feed parser, {@code ITEM_FILTER} fallback builder, and adaptive column
 * grid metrics for the {@code WireScreen} Live Manifest Completion Board mode.
 */
public final class WireScreenManifestBoard {

    private WireScreenManifestBoard() {}

    public record ManifestRowEntry(
            MatchSpec spec,
            long inStock,
            int targetCount,
            boolean craftable,
            boolean crafting
    ) {
        public ManifestRowEntry {
            spec = CompiledManifestData.normalizeIdentity(spec);
            inStock = Math.max(0L, inStock);
            targetCount = Math.max(1, Math.min(CompiledManifestData.MAX_ROW_COUNT, targetCount));
        }

        public boolean isSatisfied() {
            return inStock >= targetCount;
        }

        public int missingCount() {
            return (int) Math.max(0L, Math.min(CompiledManifestData.MAX_ROW_COUNT, targetCount - inStock));
        }

        public double rowProgress() {
            return targetCount <= 0 ? 1.0 : Math.min(1.0, (double) inStock / targetCount);
        }

        public String shortName(int maxChars) {
            if (spec.isEmpty()) {
                return "-";
            }
            String raw = spec.isTag() ? "#" + spec.id() : spec.id();
            if (raw.startsWith("minecraft:")) {
                raw = raw.substring("minecraft:".length());
            } else if (raw.startsWith("#minecraft:")) {
                raw = "#" + raw.substring("#minecraft:".length());
            }
            int cap = Math.max(2, maxChars);
            return raw.length() > cap ? raw.substring(0, Math.max(1, cap - 2)) + ".." : raw;
        }

        public String compactCount() {
            return formatCompactLong(inStock) + "/" + formatCompactLong(targetCount);
        }

        public String statusTag() {
            if (isSatisfied()) return "OK";
            if (crafting) return "CRFT";
            if (craftable) return "AUTO";
            return "";
        }
    }

    public record ManifestBoardSnapshot(
            List<ManifestRowEntry> rows,
            int completedRows,
            int totalRows,
            double overallProgress,
            boolean allComplete
    ) {
        public static final ManifestBoardSnapshot EMPTY =
                new ManifestBoardSnapshot(List.of(), 0, 0, 0.0, false);

        public ManifestBoardSnapshot {
            rows = (rows == null || rows.isEmpty()) ? List.of() : List.copyOf(rows);
            totalRows = Math.max(rows.size(), Math.max(0, totalRows));
            completedRows = Math.max(0, Math.min(totalRows, completedRows));
            overallProgress = Double.isFinite(overallProgress)
                    ? Math.max(0.0, Math.min(1.0, overallProgress))
                    : 0.0;
        }

        public boolean isEmpty() {
            return rows.isEmpty();
        }

        public boolean visuallyEquals(ManifestBoardSnapshot other) {
            if (other == null) {
                return false;
            }
            return completedRows == other.completedRows
                    && totalRows == other.totalRows
                    && allComplete == other.allComplete
                    && Math.abs(overallProgress - other.overallProgress) < 1e-3
                    && Objects.equals(rows, other.rows);
        }
    }

    public record BoardGridMetrics(
            int cols,
            int rowsPerCol,
            float colW,
            float rowH,
            float topY,
            int visibleCount,
            int overflowCount
    ) {}

    public static ManifestBoardSnapshot fromRowStatuses(List<ManifestLogic.RowStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return ManifestBoardSnapshot.EMPTY;
        }
        int limit = Math.min(CompiledManifestData.MAX_ROWS, statuses.size());
        List<ManifestRowEntry> entries = new ArrayList<>(limit);
        long weightedHave = 0L;
        long weightedTotal = 0L;
        int completed = 0;

        for (int i = 0; i < limit; i++) {
            ManifestLogic.RowStatus rs = statuses.get(i);
            if (rs == null || rs.spec().isEmpty()) {
                continue;
            }
            ManifestRowEntry entry = new ManifestRowEntry(
                    rs.spec(), rs.inStock(), rs.targetCount(), rs.craftable(), rs.crafting()
            );
            entries.add(entry);
            weightedTotal += entry.targetCount();
            weightedHave += Math.min(entry.inStock(), entry.targetCount());
            if (entry.isSatisfied()) {
                completed++;
            }
        }
        if (entries.isEmpty()) {
            return ManifestBoardSnapshot.EMPTY;
        }
        double prog = weightedTotal <= 0L ? 0.0 : Math.min(1.0, (double) weightedHave / weightedTotal);
        return new ManifestBoardSnapshot(entries, completed, entries.size(), prog, completed == entries.size());
    }

    public static ManifestBoardSnapshot parseFromFeed(String rawFeed) {
        return fromRowStatuses(ManifestLogic.parseStructuredFeed(rawFeed));
    }

    public static boolean looksLikeStructuredManifest(String text) {
        return text != null && text.indexOf('|') > 0 && !ManifestLogic.parseStructuredFeed(text).isEmpty();
    }

    /**
     * Extracts a {@link ManifestBoardSnapshot} from either a structured {@code Manifest Chip}
     * string feed (on {@code Text} or {@code In_1..In_16}) or paired direct {@code ITEM_FILTER}
     * (and optional adjacent {@code NUMBER} in-stock count) wire inputs.
     */
    public static ManifestBoardSnapshot extractFromInputs(
            WireValue[] values,
            boolean[] activeMask,
            WireValue textInput,
            boolean textConnected
    ) {
        if (textConnected && textInput != null && textInput.type() == PortType.STRING) {
            String raw = textInput.asString();
            if (looksLikeStructuredManifest(raw)) {
                return parseFromFeed(raw);
            }
        }
        if (values != null) {
            for (int i = 0; i < values.length; i++) {
                WireValue v = values[i];
                if (v == null || v.type() != PortType.STRING) {
                    continue;
                }
                if (activeMask != null && i < activeMask.length && !activeMask[i]) {
                    continue;
                }
                String raw = v.asString();
                if (looksLikeStructuredManifest(raw)) {
                    return parseFromFeed(raw);
                }
            }
            // Fallback: build rows directly from wired ITEM_FILTER (+ optional adjacent NUMBER stock)
            List<ManifestLogic.RowStatus> fallback = new ArrayList<>();
            for (int i = 0; i < values.length; i++) {
                WireValue v = values[i];
                if (v == null || v.type() != PortType.ITEM_FILTER) {
                    continue;
                }
                MatchSpec spec = v.asItemFilter();
                if (spec == null || spec.isEmpty()) {
                    continue;
                }
                long inStock = 0L;
                if (i + 1 < values.length && values[i + 1] != null && values[i + 1].type() == PortType.NUMBER) {
                    boolean nextActive = activeMask == null || (i + 1 < activeMask.length && activeMask[i + 1]);
                    if (nextActive) {
                        inStock = Math.max(0L, Math.round(values[i + 1].asNumber()));
                    }
                }
                int target = Math.max(1, spec.count());
                fallback.add(new ManifestLogic.RowStatus(spec, inStock, target, false, false));
            }
            if (!fallback.isEmpty()) {
                return fromRowStatuses(fallback);
            }
        }
        return ManifestBoardSnapshot.EMPTY;
    }

    /** Returns {@code true} strictly when a structured {@code |}-delimited manifest feed is present. */
    public static boolean hasStructuredFeedInput(
            WireValue[] values,
            boolean[] activeMask,
            WireValue textInput,
            boolean textConnected
    ) {
        if (textConnected && textInput != null && textInput.type() == PortType.STRING
                && looksLikeStructuredManifest(textInput.asString())) {
            return true;
        }
        if (values != null) {
            for (int i = 0; i < values.length; i++) {
                boolean active = activeMask == null || (i < activeMask.length && activeMask[i]);
                WireValue v = values[i];
                if (active && v != null && v.type() == PortType.STRING
                        && looksLikeStructuredManifest(v.asString())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static BoardGridMetrics computeGridMetrics(float canvasW, float canvasH, boolean hasHeader, int rowCount) {
        float topY = hasHeader ? 33.0f : 18.0f;
        int cols = canvasW >= 210.0f ? 2 : 1;
        float padX = 5.0f;
        float gutter = 4.0f;
        float colW = (Math.max(40.0f, canvasW - padX * 2.0f) - gutter * (cols - 1)) / cols;
        float availH = Math.max(20.0f, canvasH - topY - 4.0f);
        float minRowH = 15.0f;
        int safeRows = Math.max(0, rowCount);

        int rowsPerCol = Math.max(1, (int) Math.floor(availH / minRowH));
        int capacity = cols * rowsPerCol;
        int overflow = Math.max(0, safeRows - capacity);

        if (overflow > 0 && rowsPerCol > 1) {
            rowsPerCol = Math.max(1, (int) Math.floor((availH - 9.0f) / minRowH));
            capacity = cols * rowsPerCol;
            overflow = Math.max(0, safeRows - capacity);
        }

        int visible = Math.min(safeRows, capacity);
        int rowsUsed = Math.max(1, Math.min(rowsPerCol, (visible + cols - 1) / cols));
        float effectiveH = overflow > 0 ? Math.max(minRowH, availH - 9.0f) : availH;
        float rowH = Math.min(22.0f, effectiveH / rowsUsed);

        return new BoardGridMetrics(cols, rowsPerCol, colW, rowH, topY, visible, overflow);
    }

    public static String formatCompactLong(long value) {
        if (value >= 1_000_000L) {
            return String.format(Locale.ROOT, "%.1fM", value / 1_000_000.0);
        }
        if (value >= 1_000L) {
            double k = value / 1_000.0;
            if (Math.abs(k - Math.rint(k)) < 0.05) {
                return Math.round(k) + "k";
            }
            return String.format(Locale.ROOT, "%.1fk", k);
        }
        return Long.toString(value);
    }
}
