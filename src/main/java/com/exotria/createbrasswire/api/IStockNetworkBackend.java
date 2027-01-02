package com.exotria.createbrasswire.api;

import com.exotria.createbrasswire.core.logistics.StockNetworkKey;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Pluggable read-only storage backend adapter for {@code Network Stock Link}.
 *
 * <p>Optional integrations (e.g., AE2, Refined Storage 2) register implementations via
 * {@link BrasswireAPI#registerStockBackend(IStockNetworkBackend)} without hard dependencies.
 */
public interface IStockNetworkBackend {

    record ResolvedStockNetwork(
            StockNetworkKey key,
            String displayLabel,
            Supplier<StockNetworkSnapshot> snapshotLoader
    ) {}

    /** Stable lowercase backend identifier (e.g., {@code "create_logistics"}, {@code "item_handler"}). */
    String backendId();

    /** Higher priority backends are probed first when resolving a backing block. */
    int priority();

    /**
     * Resolves a backing block into a cacheable stock network handle, or returns {@code null} if
     * this backend does not recognize the block.
     */
    @Nullable
    ResolvedStockNetwork resolve(ServerLevel level, BlockPos targetPos, Direction attachedFace);
}
