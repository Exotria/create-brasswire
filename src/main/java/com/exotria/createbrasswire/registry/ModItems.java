package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBlockItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    private ModItems() {}

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateBrasswire.MOD_ID);

    public static final DeferredItem<WiringToolItem> WIRING_TOOL =
            ITEMS.register("wiring_tool", () -> new WiringToolItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<BlockItem> WIRE_GATE =
            ITEMS.registerSimpleBlockItem("wire_gate", ModBlocks.WIRE_GATE);

    public static final DeferredItem<BlockItem> CONSTANT_VALUE =
            ITEMS.registerSimpleBlockItem("constant_value", ModBlocks.CONSTANT_VALUE);

    public static final DeferredItem<BlockItem> WIRE_BUTTON =
            ITEMS.registerSimpleBlockItem("wire_button", ModBlocks.WIRE_BUTTON);

    public static final DeferredItem<BlockItem> WIRE_INDICATOR =
            ITEMS.registerSimpleBlockItem("wire_indicator", ModBlocks.WIRE_INDICATOR);

    public static final DeferredItem<BlockItem> REDSTONE_BRIDGE =
            ITEMS.registerSimpleBlockItem("redstone_bridge", ModBlocks.REDSTONE_BRIDGE);

    // Phase 2: Create 6.0 bridges
    public static final DeferredItem<BlockItem> WIRE_DISPLAY_TARGET =
            ITEMS.registerSimpleBlockItem("wire_display_target", ModBlocks.WIRE_DISPLAY_TARGET);

    public static final DeferredItem<BlockItem> WIRE_DISPLAY_SOURCE =
            ITEMS.registerSimpleBlockItem("wire_display_source", ModBlocks.WIRE_DISPLAY_SOURCE);

    public static final DeferredItem<BlockItem> WIRE_REDSTONE_LINK =
            ITEMS.registerSimpleBlockItem("wire_redstone_link", ModBlocks.WIRE_REDSTONE_LINK);

    public static final DeferredItem<LogisticallyLinkedBlockItem> WIRE_LOGISTICS_BRIDGE =
            ITEMS.register("wire_logistics_bridge", () ->
                    new LogisticallyLinkedBlockItem(ModBlocks.WIRE_LOGISTICS_BRIDGE.get(), new Item.Properties()));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
