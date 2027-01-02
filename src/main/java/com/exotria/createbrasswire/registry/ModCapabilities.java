package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IHarmonicFieldConsumer;
import com.exotria.createbrasswire.api.IWireNode;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Registers NeoForge {@link BrasswireCapabilities#WIRE_NODE}, {@link BrasswireCapabilities#HARMONIC_FIELD},
 * {@link BrasswireCapabilities#HARMONIC_FIELD_CONSUMER}, and item handlers for native Create: Brasswire
 * block entities.
 */
public final class ModCapabilities {

    private ModCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        for (DeferredHolder<BlockEntityType<?>, ? extends BlockEntityType<?>> entry : ModBlockEntities.BLOCK_ENTITIES.getEntries()) {
            registerWireNodeType(event, entry.get());
            registerHarmonicConsumerType(event, entry.get());
        }
        event.registerBlockEntity(
                BrasswireCapabilities.HARMONIC_FIELD,
                ModBlockEntities.HARMONIC_DYNAMO.get(),
                (be, side) -> !be.isRemoved() ? be : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.HARMONIC_DYNAMO.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.RESONANT_MILL.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.BRASS_CARD_DECK.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.BRASS_PUNCHCARD_CAROUSEL.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.BRASS_PHONOGRAPH.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                ModBlockEntities.BRASS_LINEAR_THRUSTER.get(),
                (be, side) -> !be.isRemoved() ? be.getFluidHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                ModBlockEntities.BRASS_VECTOR_THRUSTER.get(),
                (be, side) -> !be.isRemoved() ? be.getFluidHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                ModBlockEntities.WIRED_SHIPYARD_NOZZLE.get(),
                (be, side) -> !be.isRemoved() ? be.getFluidHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.RESONANT_CALIBRATOR.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.PRECISION_ETCHER.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
        event.registerBlockEntity(
                BrasswireCapabilities.HARMONIC_FIELD_CONSUMER,
                ModBlockEntities.PRECISION_ETCHER.get(),
                (be, side) -> !be.isRemoved() ? be : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.LIGHTNING_HARVESTER.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.BRASS_LAUNCH_MORTAR.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.BRASS_RECALL_POD.get(),
                (be, side) -> !be.isRemoved() ? be.getItemHandler() : null
        );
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

    private static <BE extends BlockEntity> void registerHarmonicConsumerType(
            RegisterCapabilitiesEvent event,
            BlockEntityType<BE> type
    ) {
        event.registerBlockEntity(
                BrasswireCapabilities.HARMONIC_FIELD_CONSUMER,
                type,
                (be, side) -> (be instanceof IHarmonicFieldConsumer consumer && !be.isRemoved()) ? consumer : null
        );
    }
}
