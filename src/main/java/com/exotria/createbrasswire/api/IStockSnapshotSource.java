package com.exotria.createbrasswire.api;

import com.exotria.createbrasswire.core.logistics.StockNetworkKey;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot;

import javax.annotation.Nullable;

/**
 * Capability/interface exposed by blocks (such as {@code Network Stock Link}) that provide shared
 * 1-second read-only {@link StockNetworkSnapshot}s for Manifest Chips and Wire Screens.
 */
public interface IStockSnapshotSource {

    /** Returns the latest cached snapshot for the linked storage network, or {@code null} if unavailable. */
    @Nullable
    StockNetworkSnapshot sampleStockSnapshot();

    /** Returns the canonical key identifying the linked storage network, or {@code null} if unlinked. */
    @Nullable
    StockNetworkKey getStockNetworkKey();
}
