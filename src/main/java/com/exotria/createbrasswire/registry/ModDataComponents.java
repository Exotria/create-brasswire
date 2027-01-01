package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.content.tool.SavedChipData;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    private ModDataComponents() {}

    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, CreateBrasswire.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PendingWireSelection>> PENDING_WIRE =
            DATA_COMPONENTS.registerComponentType("pending_wire", builder -> builder
                    .persistent(PendingWireSelection.CODEC)
                    .networkSynchronized(PendingWireSelection.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WiringToolSettings>> TOOL_SETTINGS =
            DATA_COMPONENTS.registerComponentType("tool_settings", builder -> builder
                    .persistent(WiringToolSettings.CODEC)
                    .networkSynchronized(WiringToolSettings.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> TOOL_MAGAZINE =
            DATA_COMPONENTS.registerComponentType("tool_magazine", builder -> builder
                    .persistent(ItemContainerContents.CODEC)
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SavedChipData>> SAVED_CHIP_CONFIG =
            DATA_COMPONENTS.registerComponentType("saved_chip_config", builder -> builder
                    .persistent(SavedChipData.CODEC)
                    .networkSynchronized(SavedChipData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SavedChipData>> COPIED_CHIP_CONFIG =
            DATA_COMPONENTS.registerComponentType("copied_chip_config", builder -> builder
                    .persistent(SavedChipData.CODEC)
                    .networkSynchronized(SavedChipData.STREAM_CODEC));

    public static void register(IEventBus modBus) {
        DATA_COMPONENTS.register(modBus);
    }
}
