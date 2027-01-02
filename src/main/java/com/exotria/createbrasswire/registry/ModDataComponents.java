package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.tool.CircuitBlueprintData;
import com.exotria.createbrasswire.content.tool.LinkedTargetData;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.content.tool.RulerMeasureData;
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

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CircuitBlueprintData>> COPIED_CIRCUIT_BOARD =
            DATA_COMPONENTS.registerComponentType("copied_circuit_board", builder -> builder
                    .persistent(CircuitBlueprintData.CODEC)
                    .networkSynchronized(CircuitBlueprintData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RulerMeasureData>> RULER_STATE =
            DATA_COMPONENTS.registerComponentType("ruler_state", builder -> builder
                    .persistent(RulerMeasureData.CODEC)
                    .networkSynchronized(RulerMeasureData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<LinkedTargetData>> LINKED_TARGET =
            DATA_COMPONENTS.registerComponentType("linked_target", builder -> builder
                    .persistent(LinkedTargetData.CODEC)
                    .networkSynchronized(LinkedTargetData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> PRECISION_LENS_INSTALLED =
            DATA_COMPONENTS.registerComponentType("precision_lens_installed", builder -> builder
                    .persistent(com.mojang.serialization.Codec.BOOL)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> RESONANT_CHARGE =
            DATA_COMPONENTS.registerComponentType("resonant_charge", builder -> builder
                    .persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> ORE_FREQUENCY =
            DATA_COMPONENTS.registerComponentType("ore_frequency", builder -> builder
                    .persistent(com.mojang.serialization.Codec.FLOAT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.FLOAT));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.exotria.createbrasswire.core.punchcard.PunchcardData>> PUNCHCARD_DATA =
            DATA_COMPONENTS.registerComponentType("punchcard_data", builder -> builder
                    .persistent(com.exotria.createbrasswire.content.punchcard.PunchcardDataNbt.CODEC)
                    .networkSynchronized(com.exotria.createbrasswire.content.punchcard.PunchcardDataNbt.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.exotria.createbrasswire.core.logistics.CompiledManifestData>> COMPILED_MANIFEST =
            DATA_COMPONENTS.registerComponentType("compiled_manifest", builder -> builder
                    .persistent(com.exotria.createbrasswire.content.logistics.CompiledManifestDataNbt.CODEC)
                    .networkSynchronized(com.exotria.createbrasswire.content.logistics.CompiledManifestDataNbt.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.exotria.createbrasswire.core.phonograph.VinylRecordData>> VINYL_RECORD_DATA =
            DATA_COMPONENTS.registerComponentType("vinyl_record_data", builder -> builder
                    .persistent(com.exotria.createbrasswire.content.phonograph.VinylRecordDataNbt.CODEC)
                    .networkSynchronized(com.exotria.createbrasswire.content.phonograph.VinylRecordDataNbt.STREAM_CODEC));

    public static void register(IEventBus modBus) {
        DATA_COMPONENTS.register(modBus);
    }
}
