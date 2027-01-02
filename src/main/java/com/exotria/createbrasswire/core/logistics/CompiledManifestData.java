package com.exotria.createbrasswire.core.logistics;

import com.exotria.createbrasswire.core.value.MatchSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable, versioned compiled shopping-list manifest stored on {@code Manifest / Recipe Chip}
 * slots and item {@code DataComponents}.
 *
 * <p>Freezes a resolved breakdown tree into a flat list of {@code {MatchSpec, targetCount}} pairs
 * so runtime evaluation never touches {@code RecipeManager}.
 */
public record CompiledManifestData(
        int schemaVersion,
        String title,
        List<ManifestRow> rows
) {
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_ROWS = 32;
    public static final int MAX_ROW_COUNT = 65536;
    public static final int MAX_TITLE_LENGTH = 48;

    public static final CompiledManifestData EMPTY = new CompiledManifestData(SCHEMA_VERSION, "", List.of());

    public record ManifestRow(MatchSpec spec, int targetCount) {
        public ManifestRow {
            spec = normalizeIdentity(spec);
            targetCount = Math.max(1, Math.min(MAX_ROW_COUNT, targetCount));
        }

        public boolean isEmpty() {
            return spec.isEmpty();
        }
    }

    public CompiledManifestData {
        schemaVersion = schemaVersion <= 0 ? SCHEMA_VERSION : schemaVersion;
        title = truncate(Objects.requireNonNullElse(title, "").trim(), MAX_TITLE_LENGTH);
        if (rows == null || rows.isEmpty()) {
            rows = List.of();
        } else {
            List<ManifestRow> clean = new ArrayList<>(Math.min(rows.size(), MAX_ROWS));
            for (ManifestRow row : rows) {
                if (clean.size() >= MAX_ROWS) {
                    break;
                }
                if (row != null && !row.isEmpty()) {
                    clean.add(row);
                }
            }
            rows = clean.isEmpty() ? List.of() : List.copyOf(clean);
        }
    }

    /**
     * Compiles raw rows into an immutable manifest, merging duplicate {@code (kind, id)} entries
     * in insertion order and clamping counts and row limit.
     */
    public static CompiledManifestData compile(String title, List<ManifestRow> rawRows) {
        if (rawRows == null || rawRows.isEmpty()) {
            String cleanTitle = truncate(Objects.requireNonNullElse(title, "").trim(), MAX_TITLE_LENGTH);
            return cleanTitle.isEmpty() ? EMPTY : new CompiledManifestData(SCHEMA_VERSION, cleanTitle, List.of());
        }
        Map<String, ManifestRow> merged = new LinkedHashMap<>();
        for (ManifestRow row : rawRows) {
            if (row == null || row.isEmpty()) {
                continue;
            }
            MatchSpec idSpec = normalizeIdentity(row.spec());
            String key = idSpec.kind().serializedName() + ":" + idSpec.id();
            ManifestRow existing = merged.get(key);
            if (existing != null) {
                long sum = (long) existing.targetCount() + row.targetCount();
                int clamped = (int) Math.min(MAX_ROW_COUNT, sum);
                merged.put(key, new ManifestRow(idSpec, clamped));
            } else if (merged.size() < MAX_ROWS) {
                merged.put(key, new ManifestRow(idSpec, row.targetCount()));
            }
        }
        return new CompiledManifestData(SCHEMA_VERSION, title, List.copyOf(merged.values()));
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }

    public int rowCount() {
        return rows.size();
    }

    /** Ordered list of row predicates ready for {@link StockNetworkSnapshot#evaluateManifestSinglePass}. */
    public List<MatchSpec> specs() {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<MatchSpec> result = new ArrayList<>(rows.size());
        for (ManifestRow row : rows) {
            result.add(row.spec());
        }
        return result;
    }

    /** Formats as {@code id=count;...} compatible with {@link CreateBridgeLogic#parseManifest(String)}. */
    public String toRequesterManifestString() {
        if (rows.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(rows.size(), CreateBridgeLogic.MAX_MANIFEST_ENTRIES);
        for (int i = 0; i < limit; i++) {
            ManifestRow row = rows.get(i);
            if (i > 0) {
                sb.append(';');
            }
            String prefix = row.spec().isTag() ? "#" : "";
            sb.append(prefix).append(row.spec().id()).append('=').append(Math.min(row.targetCount(), CreateBridgeLogic.MAX_REQUEST_COUNT));
        }
        return sb.toString();
    }

    public static MatchSpec normalizeIdentity(MatchSpec spec) {
        if (spec == null || spec.isEmpty()) {
            return MatchSpec.EMPTY;
        }
        return spec.isTag() ? MatchSpec.ofTag(spec.id()) : MatchSpec.ofItem(spec.id());
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        int cap = Math.max(0, maxLength);
        return value.length() > cap ? value.substring(0, cap) : value;
    }
}
