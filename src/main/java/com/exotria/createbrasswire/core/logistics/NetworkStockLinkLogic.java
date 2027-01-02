package com.exotria.createbrasswire.core.logistics;

import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.WireValue;

/**
 * Pure-Java query resolution, evaluation, visual-state, and sanitization rules for the
 * {@code Network Stock Link} read-only storage bridge.
 */
public final class NetworkStockLinkLogic {

    public static final int POLL_INTERVAL_TICKS = 20;
    public static final int MAX_LABEL_LENGTH = 48;
    public static final int MAX_FILTER_STRING_LENGTH = 128;
    public static final int MAX_SCANNED_SLOTS = 4096;

    public enum LinkVisualState {
        UNLINKED("unlinked"),
        ONLINE("online"),
        IN_STOCK("in_stock"),
        CRAFTING("crafting");

        private final String serializedName;

        LinkVisualState(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }
    }

    public record EvaluatedOutputs(
            long inStock,
            boolean craftable,
            boolean crafting,
            long totalItems,
            boolean online,
            String backendId,
            MatchSpec activeQuery,
            LinkVisualState visualState
    ) {}

    private NetworkStockLinkLogic() {}

    /**
     * Resolves a wired query from the {@code Query} ({@code ItemFilter} or string) and
     * advanced {@code QueryId} (string) inputs.
     */
    public static MatchSpec parseWireQuery(WireValue queryValue, WireValue queryIdValue) {
        if (queryValue instanceof WireValue.ItemFilterValue f && !f.spec().isEmpty()) {
            return f.spec();
        }
        if (queryValue instanceof WireValue.StringValue s && !s.value().isBlank()) {
            MatchSpec parsed = MatchSpec.parse(s.value());
            if (!parsed.isEmpty()) {
                return parsed;
            }
        }
        if (queryIdValue != null) {
            String raw = queryIdValue.asString();
            if (raw != null && !raw.isBlank()) {
                MatchSpec parsed = MatchSpec.parse(raw);
                if (!parsed.isEmpty()) {
                    return parsed;
                }
            }
        }
        return MatchSpec.EMPTY;
    }

    public static MatchSpec resolveEffectiveQuery(MatchSpec wiredQuery, MatchSpec fallbackFilter) {
        if (wiredQuery != null && !wiredQuery.isEmpty()) {
            return wiredQuery;
        }
        if (fallbackFilter != null && !fallbackFilter.isEmpty()) {
            return fallbackFilter;
        }
        return MatchSpec.EMPTY;
    }

    public static EvaluatedOutputs evaluate(StockNetworkSnapshot snapshot, MatchSpec effectiveQuery) {
        StockNetworkSnapshot snap = snapshot != null ? snapshot : StockNetworkSnapshot.OFFLINE;
        MatchSpec query = effectiveQuery != null ? effectiveQuery : MatchSpec.EMPTY;
        StockNetworkSnapshot.StockQueryResult result = snap.query(query);

        LinkVisualState visual;
        if (!snap.online()) {
            visual = LinkVisualState.UNLINKED;
        } else if (result.crafting()) {
            visual = LinkVisualState.CRAFTING;
        } else if (!query.isEmpty() && result.inStock() > 0L) {
            visual = LinkVisualState.IN_STOCK;
        } else {
            visual = LinkVisualState.ONLINE;
        }

        return new EvaluatedOutputs(
                result.inStock(),
                result.craftable(),
                result.crafting(),
                snap.totalItems(),
                snap.online(),
                snap.backendId(),
                query,
                visual
        );
    }

    public static String sanitizeLabel(String raw) {
        return WireValue.truncateString(raw == null ? "" : raw.trim(), MAX_LABEL_LENGTH);
    }

    public static MatchSpec parseFallbackFilter(String raw) {
        if (raw == null || raw.isBlank()) {
            return MatchSpec.EMPTY;
        }
        return MatchSpec.parse(WireValue.truncateString(raw.trim(), MAX_FILTER_STRING_LENGTH));
    }
}
