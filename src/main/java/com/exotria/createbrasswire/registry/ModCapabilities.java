package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IWireNode;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Registers NeoForge {@link BrasswireCapabilities#WIRE_NODE} for all native Create: Brasswire
 * block entities.
 */
public final class ModCapabilities {

    private ModCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        for (DeferredHolder<BlockEntityType<?>, ? extends BlockEntityType<?>> entry : ModBlockEntities.BLOCK_ENTITIES.getEntries()) {
            registerWireNodeType(event, entry.get());
        }
    }

    private static <BE extends BlockEntity> void registerWireNodeType(
            RegisterCapabilitiesEvent event,
            BlockEntityType<BE> type
    ) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                type,
                (be, side) -> (be instanceof IWireNode node && !be.isRemoved()) ? node : null
        );
    }
}
