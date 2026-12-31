package com.exotria.createbrasswire.core.logistics;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Pure-Java TTL cache sharing one storage-network snapshot per network key (e.g. Create Logistics
 * UUID, AE2 grid, RS2 network) across any number of stock bridges and manifests.
 *
 * <p>Prevents N bridges querying the same network from running N redundant full-inventory scans
 * every second, while supporting explicit invalidation after stock requests and periodic expiry
 * sweeps so abandoned networks never leak memory.
 */
public final class NetworkSnapshotCache<K, V> {

    private record Entry<V>(V value, long capturedTick) {}

    private final int ttlTicks;
    private final Map<K, Entry<V>> entries = new HashMap<>();

    public NetworkSnapshotCache(int ttlTicks) {
        this.ttlTicks = Math.max(1, ttlTicks);
    }

    /**
     * Returns the cached snapshot for {@code key} if still within {@code ttlTicks} of
     * {@code currentTick}, otherwise invokes {@code loader} once, caches the result (including
     * {@code null}), and returns it.
     */
    public V getOrCompute(K key, long currentTick, Supplier<V> loader) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(loader, "loader");
        Entry<V> existing = entries.get(key);
        if (existing != null) {
            long age = currentTick - existing.capturedTick();
            if (age >= 0 && age < ttlTicks) {
                return existing.value();
            }
        }
        V fresh = loader.get();
        entries.put(key, new Entry<>(fresh, currentTick));
        return fresh;
    }

    /**
     * Forces the next lookup for {@code key} to fetch a fresh snapshot (e.g. after a stock request).
     */
    public void invalidate(K key) {
        if (key != null) {
            entries.remove(key);
        }
    }

    /**
     * Removes all entries older than {@code ttlTicks} (or captured in the future after a time reset).
     *
     * @return number of evicted entries
     */
    public int evictExpired(long currentTick) {
        int evicted = 0;
        Iterator<Map.Entry<K, Entry<V>>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry<V> e = it.next().getValue();
            long age = currentTick - e.capturedTick();
            if (age < 0 || age >= ttlTicks) {
                it.remove();
                evicted++;
            }
        }
        return evicted;
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        entries.clear();
    }
}
