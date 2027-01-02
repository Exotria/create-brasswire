package com.exotria.createbrasswire.core.logistics;

import com.exotria.createbrasswire.core.value.MatchSpec;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable pure-Java 1-second snapshot of a linked storage network or container.
 *
 * <p>Supports O(1) exact item lookups, single-pass manifest evaluation across mixed exact items
 * and {@code #tag} predicates, and saturating count aggregation for large modded networks.
 */
public final class StockNetworkSnapshot {

    public static final StockNetworkSnapshot OFFLINE = new Builder("unlinked", "", false).build();

    public record StockItemEntry(
            String itemId,
            Set<String> tagIds,
            long inStock,
            boolean craftable,
            boolean crafting
    ) {
        public StockItemEntry {
            itemId = normalizeId(itemId);
            inStock = Math.max(0L, inStock);
            if (tagIds == null || tagIds.isEmpty()) {
                tagIds = Set.of();
            } else {
                Set<String> normalized = new HashSet<>(tagIds.size());
                for (String tag : tagIds) {
                    String clean = normalizeTagId(tag);
                    if (!clean.isEmpty()) {
                        normalized.add(clean);
                    }
                }
                tagIds = normalized.isEmpty() ? Set.of() : Set.copyOf(normalized);
            }
        }
    }

    public record StockQueryResult(long inStock, boolean craftable, boolean crafting) {
        public static final StockQueryResult EMPTY = new StockQueryResult(0L, false, false);

        public StockQueryResult {
            inStock = Math.max(0L, inStock);
        }
    }

    private final String backendId;
    private final String networkLabel;
    private final boolean online;
    private final long totalItems;
    private final List<StockItemEntry> entries;
    private final Map<String, StockItemEntry> byItemId;

    private StockNetworkSnapshot(
            String backendId,
            String networkLabel,
            boolean online,
            long totalItems,
            List<StockItemEntry> entries,
            Map<String, StockItemEntry> byItemId
    ) {
        this.backendId = backendId;
        this.networkLabel = networkLabel;
        this.online = online;
        this.totalItems = totalItems;
        this.entries = entries;
        this.byItemId = byItemId;
    }

    public String backendId() {
        return backendId;
    }

    public String networkLabel() {
        return networkLabel;
    }

    public boolean online() {
        return online;
    }

    public long totalItems() {
        return totalItems;
    }

    public List<StockItemEntry> entries() {
        return entries;
    }

    public Map<String, StockItemEntry> byItemId() {
        return byItemId;
    }

    /**
     * Queries a single {@link MatchSpec} (exact item or {@code #tag}) against this snapshot.
     */
    public StockQueryResult query(MatchSpec spec) {
        if (!online || spec == null || spec.isEmpty()) {
            return StockQueryResult.EMPTY;
        }
        if (spec.kind() == MatchSpec.Kind.ITEM) {
            StockItemEntry entry = byItemId.get(normalizeId(spec.id()));
            if (entry == null) {
                return StockQueryResult.EMPTY;
            }
            return new StockQueryResult(entry.inStock(), entry.craftable(), entry.crafting());
        }
        if (spec.kind() == MatchSpec.Kind.TAG) {
            String targetTag = normalizeTagId(spec.id());
            if (targetTag.isEmpty()) {
                return StockQueryResult.EMPTY;
            }
            long count = 0L;
            boolean craftable = false;
            boolean crafting = false;
            for (StockItemEntry entry : entries) {
                if (entry.tagIds().contains(targetTag)) {
                    count = saturatingAdd(count, entry.inStock());
                    craftable |= entry.craftable();
                    crafting |= entry.crafting();
                }
            }
            return new StockQueryResult(count, craftable, crafting);
        }
        return StockQueryResult.EMPTY;
    }

    /**
     * Evaluates an entire manifest list against this snapshot in a single pass over {@link #entries}.
     * Exact items resolve in O(1) via {@link #byItemId}, and all {@code #tag} predicates accumulate
     * simultaneously in one scan.
     */
    public List<StockQueryResult> evaluateManifestSinglePass(List<MatchSpec> specs) {
        if (specs == null || specs.isEmpty()) {
            return List.of();
        }
        if (!online) {
            return Collections.nCopies(specs.size(), StockQueryResult.EMPTY);
        }

        Map<String, TagAccumulator> tagAccumulators = null;
        for (MatchSpec spec : specs) {
            if (spec != null && spec.kind() == MatchSpec.Kind.TAG) {
                String tagId = normalizeTagId(spec.id());
                if (!tagId.isEmpty()) {
                    if (tagAccumulators == null) {
                        tagAccumulators = new HashMap<>();
                    }
                    tagAccumulators.computeIfAbsent(tagId, k -> new TagAccumulator());
                }
            }
        }

        if (tagAccumulators != null) {
            for (StockItemEntry entry : entries) {
                Set<String> tags = entry.tagIds();
                if (tags.isEmpty()) {
                    continue;
                }
                for (String tag : tags) {
                    TagAccumulator acc = tagAccumulators.get(tag);
                    if (acc != null) {
                        acc.count = saturatingAdd(acc.count, entry.inStock());
                        acc.craftable |= entry.craftable();
                        acc.crafting |= entry.crafting();
                    }
                }
            }
        }

        List<StockQueryResult> results = new ArrayList<>(specs.size());
        for (MatchSpec spec : specs) {
            if (spec == null || spec.isEmpty()) {
                results.add(StockQueryResult.EMPTY);
            } else if (spec.kind() == MatchSpec.Kind.ITEM) {
                StockItemEntry entry = byItemId.get(normalizeId(spec.id()));
                results.add(entry == null
                        ? StockQueryResult.EMPTY
                        : new StockQueryResult(entry.inStock(), entry.craftable(), entry.crafting()));
            } else if (spec.kind() == MatchSpec.Kind.TAG && tagAccumulators != null) {
                TagAccumulator acc = tagAccumulators.get(normalizeTagId(spec.id()));
                results.add(acc == null
                        ? StockQueryResult.EMPTY
                        : new StockQueryResult(acc.count, acc.craftable, acc.crafting));
            } else {
                results.add(StockQueryResult.EMPTY);
            }
        }
        return List.copyOf(results);
    }

    public static long saturatingAdd(long a, long b) {
        if (b <= 0L) {
            return a;
        }
        if (a >= Long.MAX_VALUE - b) {
            return Long.MAX_VALUE;
        }
        return a + b;
    }

    private static String normalizeId(String raw) {
        return Objects.requireNonNullElse(raw, "").trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeTagId(String raw) {
        String clean = Objects.requireNonNullElse(raw, "").trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1).trim();
        }
        return clean.toLowerCase(Locale.ROOT);
    }

    private static final class TagAccumulator {
        long count = 0L;
        boolean craftable = false;
        boolean crafting = false;
    }

    private static final class MutableEntry {
        final String itemId;
        final Set<String> tagIds = new HashSet<>();
        long inStock = 0L;
        boolean craftable = false;
        boolean crafting = false;

        MutableEntry(String itemId) {
            this.itemId = itemId;
        }
    }

    public static final class Builder {
        private final String backendId;
        private final String networkLabel;
        private final boolean online;
        private final Map<String, MutableEntry> merged = new LinkedHashMap<>();

        public Builder(String backendId, String networkLabel, boolean online) {
            this.backendId = normalizeId(backendId);
            this.networkLabel = Objects.requireNonNullElse(networkLabel, "").trim();
            this.online = online;
        }

        public Builder add(
                String itemId,
                Collection<String> tagIds,
                long count,
                boolean craftable,
                boolean crafting
        ) {
            String key = normalizeId(itemId);
            long safeCount = Math.max(0L, count);
            if (key.isEmpty() || (safeCount == 0L && !craftable && !crafting)) {
                return this;
            }
            MutableEntry entry = merged.computeIfAbsent(key, MutableEntry::new);
            entry.inStock = saturatingAdd(entry.inStock, safeCount);
            entry.craftable |= craftable;
            entry.crafting |= crafting;
            if (tagIds != null && !tagIds.isEmpty()) {
                for (String tag : tagIds) {
                    String cleanTag = normalizeTagId(tag);
                    if (!cleanTag.isEmpty()) {
                        entry.tagIds.add(cleanTag);
                    }
                }
            }
            return this;
        }

        public StockNetworkSnapshot build() {
            if (merged.isEmpty()) {
                return new StockNetworkSnapshot(backendId, networkLabel, online, 0L, List.of(), Map.of());
            }
            List<StockItemEntry> entryList = new ArrayList<>(merged.size());
            Map<String, StockItemEntry> itemMap = new LinkedHashMap<>(merged.size());
            long total = 0L;
            for (MutableEntry m : merged.values()) {
                StockItemEntry immutable = new StockItemEntry(
                        m.itemId,
                        m.tagIds.isEmpty() ? Set.of() : Set.copyOf(m.tagIds),
                        m.inStock,
                        m.craftable,
                        m.crafting
                );
                entryList.add(immutable);
                itemMap.put(immutable.itemId(), immutable);
                total = saturatingAdd(total, immutable.inStock());
            }
            return new StockNetworkSnapshot(
                    backendId,
                    networkLabel,
                    online,
                    total,
                    List.copyOf(entryList),
                    Collections.unmodifiableMap(itemMap)
            );
        }
    }
}
