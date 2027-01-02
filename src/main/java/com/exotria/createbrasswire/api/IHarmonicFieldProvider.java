package com.exotria.createbrasswire.api;

import net.minecraft.core.BlockPos;

/**
 * Public NeoForge capability contract for a block that supplies a local magnetic field bus
 * (implemented by the Harmonic Dynamo).
 */
public interface IHarmonicFieldProvider {

    /** Returns the provider's current magnetic field snapshot. */
    HarmonicFieldState getFieldState();

    /** Returns the maximum Euclidean bus radius (in blocks) over which machines may draw field power. */
    double getBusRadius();

    /**
     * Reports active load drawn by a consumer machine. Implementations should apply a short lease
     * TTL so removed or unloaded consumers release their load automatically.
     */
    void reportConsumerLoad(BlockPos consumerPos, double loadUnits, long gameTime);
}
