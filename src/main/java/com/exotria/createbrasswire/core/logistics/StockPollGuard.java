package com.exotria.createbrasswire.core.logistics;

/**
 * Pure-Java safety guard for Create 6.0 {@code LogisticsManager.getSummaryOfNetwork(...)}.
 *
 * <p>When all stock links on a network are unloaded, Create's summary cache returns an empty
 * summary with {@code contributingLinks == 0}. This guard holds the previous stock count and
 * marks {@code networkReady = false} so automated circuits do not treat unloaded chunks as
 * empty storage and spam emergency restock orders.
 */
public final class StockPollGuard {

    public record StockPollResult(int count, boolean networkReady, int contributingLinks) {}

    private StockPollGuard() {}

    public static StockPollResult resolve(int previousCount, int rawCount, int contributingLinks) {
        if (contributingLinks <= 0) {
            return new StockPollResult(Math.max(0, previousCount), false, 0);
        }
        return new StockPollResult(Math.max(0, rawCount), true, contributingLinks);
    }
}
