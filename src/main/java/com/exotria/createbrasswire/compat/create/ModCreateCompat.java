package com.exotria.createbrasswire.compat.create;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.registry.ModBlocks;
import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.api.behaviour.display.DisplayTarget;
import com.simibubi.create.api.registry.CreateRegistries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers Create 6.0 Display Source and Display Target types and binds them to
 * Create: Brasswire's bridge blocks during common setup.
 */
public final class ModCreateCompat {
    private ModCreateCompat() {}

    public static final DeferredRegister<DisplayTarget> DISPLAY_TARGETS =
            DeferredRegister.create(CreateRegistries.DISPLAY_TARGET, CreateBrasswire.MOD_ID);

    public static final DeferredRegister<DisplaySource> DISPLAY_SOURCES =
            DeferredRegister.create(CreateRegistries.DISPLAY_SOURCE, CreateBrasswire.MOD_ID);

    public static final DeferredHolder<DisplayTarget, BrasswireDisplayTarget> WIRE_DISPLAY_TARGET =
            DISPLAY_TARGETS.register("wire_display_target", BrasswireDisplayTarget::new);

    public static final DeferredHolder<DisplaySource, BrasswireDisplaySource> WIRE_DISPLAY_SOURCE =
            DISPLAY_SOURCES.register("wire_display_source", BrasswireDisplaySource::new);

    public static void register(IEventBus modEventBus) {
        DISPLAY_TARGETS.register(modEventBus);
        DISPLAY_SOURCES.register(modEventBus);
        modEventBus.addListener(ModCreateCompat::onCommonSetup);
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            DisplayTarget.BY_BLOCK.register(ModBlocks.WIRE_DISPLAY_TARGET.get(), WIRE_DISPLAY_TARGET.get());
            DisplaySource.BY_BLOCK.add(ModBlocks.WIRE_DISPLAY_SOURCE.get(), WIRE_DISPLAY_SOURCE.get());
        });
    }
}
