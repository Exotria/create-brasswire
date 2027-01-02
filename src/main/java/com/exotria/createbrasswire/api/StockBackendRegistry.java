package com.exotria.createbrasswire.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe registry of {@link IStockNetworkBackend} providers ordered by descending priority.
 */
public final class StockBackendRegistry {

    private static final CopyOnWriteArrayList<IStockNetworkBackend> BACKENDS = new CopyOnWriteArrayList<>();

    private StockBackendRegistry() {}

    public static synchronized void register(IStockNetworkBackend backend) {
        Objects.requireNonNull(backend, "backend");
        String id = backend.backendId();
        List<IStockNetworkBackend> updated = new ArrayList<>(BACKENDS.size() + 1);
        for (IStockNetworkBackend existing : BACKENDS) {
            if (!existing.backendId().equalsIgnoreCase(id)) {
                updated.add(existing);
            }
        }
        updated.add(backend);
        updated.sort(Comparator.comparingInt(IStockNetworkBackend::priority).reversed()
                .thenComparing(IStockNetworkBackend::backendId));
        BACKENDS.clear();
        BACKENDS.addAll(updated);
    }

    @Nullable
    public static IStockNetworkBackend.ResolvedStockNetwork resolve(
            ServerLevel level,
            BlockPos targetPos,
            Direction attachedFace
    ) {
        if (level == null || targetPos == null || !level.isLoaded(targetPos)) {
            return null;
        }
        for (IStockNetworkBackend backend : BACKENDS) {
            IStockNetworkBackend.ResolvedStockNetwork resolved = backend.resolve(level, targetPos, attachedFace);
            if (resolved != null) {
                return resolved;
            }
        }
        return null;
    }

    public static List<IStockNetworkBackend> getRegisteredBackends() {
        return List.copyOf(BACKENDS);
    }
}
