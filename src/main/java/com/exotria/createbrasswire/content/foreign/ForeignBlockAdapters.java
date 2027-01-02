package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * Registers read-only {@link BrasswireCapabilities#WIRE_NODE} adapters for foreign blocks using
 * a strict 3-tier {@link net.neoforged.bus.api.EventPriority} order (zero Mixins):
 *
 * <ol>
 *     <li>{@code NORMAL}: Native Brasswire blocks ({@code ModCapabilities}) and any third-party mods
 *         providing their own {@code WIRE_NODE} capability.</li>
 *     <li>{@code LOW}: Dedicated Vanilla 1.21.1 and soft-dep Create adapters (Slices 3-1B &amp; 3-1C)
 *         via {@link #registerDedicatedAdapters(RegisterCapabilitiesEvent)}.</li>
 *     <li>{@code LOWEST}: Universal NeoForge storage capabilities ({@code EnergyStorage},
 *         {@code FluidHandler}, {@code ItemHandler}) and the generic {@code hasAnalogOutputSignal()}
 *         catch-all fallback via {@link #registerUniversalFallbacks(RegisterCapabilitiesEvent)}.</li>
 * </ol>
 */
public final class ForeignBlockAdapters {

    private ForeignBlockAdapters() {}

    /**
     * Hook for dedicated Vanilla 1.21.1 and soft-dep Create read-only adapters (registered at
     * {@code EventPriority.LOW} so they take precedence over universal fallbacks without overriding
     * native or third-party {@code WIRE_NODE} providers).
     */
    public static void registerDedicatedAdapters(RegisterCapabilitiesEvent event) {
        WritableForeignAdapters.registerVanillaWritable(event);
        VanillaBlockAdapters.register(event);
        if (net.neoforged.fml.ModList.get().isLoaded("create")) {
            WritableForeignAdapters.registerCreateWritable(event);
            com.exotria.createbrasswire.compat.create.CreateBlockAdapters.register(event);
        }
    }

    /**
     * Registers universal read-only {@link UniversalCapabilityWireNode} fallbacks for any
     * non-Brasswire block that already exposes Energy/Fluid/Item capabilities or a vanilla
     * comparator signal, skipping plain terrain blocks completely.
     */
    public static void registerUniversalFallbacks(RegisterCapabilitiesEvent event) {
        int registeredCount = 0;

        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof AbstractWireBlock) {
                continue;
            }
            if (event.isBlockRegistered(BrasswireCapabilities.WIRE_NODE, block)) {
                continue;
            }

            boolean mayHaveEnergy = event.isBlockRegistered(Capabilities.EnergyStorage.BLOCK, block);
            boolean mayHaveFluid = event.isBlockRegistered(Capabilities.FluidHandler.BLOCK, block);
            boolean mayHaveItem = event.isBlockRegistered(Capabilities.ItemHandler.BLOCK, block);
            boolean mayHaveAnalog = block.defaultBlockState().hasAnalogOutputSignal();

            if (!(mayHaveEnergy || mayHaveFluid || mayHaveItem || mayHaveAnalog)) {
                continue;
            }

            event.registerBlock(
                    BrasswireCapabilities.WIRE_NODE,
                    (level, pos, state, be, side) -> {
                        boolean hasEnergy = mayHaveEnergy
                                && UniversalCapabilityWireNode.resolveBestCapability(
                                        level, pos, Capabilities.EnergyStorage.BLOCK, side) != null;
                        boolean hasFluid = mayHaveFluid
                                && UniversalCapabilityWireNode.resolveBestCapability(
                                        level, pos, Capabilities.FluidHandler.BLOCK, side) != null;
                        boolean hasItem = mayHaveItem
                                && UniversalCapabilityWireNode.resolveBestCapability(
                                        level, pos, Capabilities.ItemHandler.BLOCK, side) != null;
                        boolean hasAnalog = state.hasAnalogOutputSignal();

                        if (!(hasEnergy || hasFluid || hasItem || hasAnalog)) {
                            return null;
                        }
                        return new UniversalCapabilityWireNode(
                                level,
                                pos,
                                state.getBlock().getName().getString(),
                                hasEnergy,
                                hasFluid,
                                hasItem,
                                hasAnalog,
                                side
                        );
                    },
                    block
            );
            registeredCount++;
        }

        CreateBrasswire.LOGGER.info(
                "[Brasswire] Registered universal read-only IWireNode fallbacks for {} blocks",
                registeredCount
        );
    }
}
