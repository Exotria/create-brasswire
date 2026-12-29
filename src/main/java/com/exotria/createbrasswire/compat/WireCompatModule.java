package com.exotria.createbrasswire.compat;

import net.neoforged.bus.api.IEventBus;

/**
 * Clean optional-addon compatibility SPI. Implementations are instantiated strictly when
 * {@code ModList.get().isLoaded(modId())} returns {@code true}, keeping zero hard dependencies.
 */
public interface WireCompatModule {

    String modId();

    String displayName();

    default void registerCommon(IEventBus modBus) {}

    default void registerClient(IEventBus modBus) {}
}
