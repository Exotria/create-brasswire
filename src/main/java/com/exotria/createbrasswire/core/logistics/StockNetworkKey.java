package com.exotria.createbrasswire.core.logistics;

import java.util.Locale;
import java.util.Objects;

/**
 * Immutable pure-Java identifier uniquely keying a shared storage-network snapshot across any
 * backend (Create Logistics UUID, NeoForge container controller pos, AE2 grid, RS2 network).
 */
public record StockNetworkKey(String backendId, String networkId) {

    public StockNetworkKey {
        backendId = Objects.requireNonNullElse(backendId, "").trim().toLowerCase(Locale.ROOT);
        networkId = Objects.requireNonNullElse(networkId, "").trim();
    }

    public boolean isValid() {
        return !backendId.isEmpty() && !networkId.isEmpty();
    }

    @Override
    public String toString() {
        return backendId + ":" + networkId;
    }
}
