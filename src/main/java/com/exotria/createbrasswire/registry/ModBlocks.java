package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.gate.WireGateBlock;
import com.exotria.createbrasswire.content.io.ConstantValueBlock;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlock;
import com.exotria.createbrasswire.content.io.WireButtonBlock;
import com.exotria.createbrasswire.content.io.WireIndicatorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    private ModBlocks() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateBrasswire.MOD_ID);

    private static BlockBehaviour.Properties wireProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.GOLD)
                .strength(1.5f, 3.0f)
                .sound(SoundType.COPPER)
                .noOcclusion();
    }

    public static final DeferredBlock<WireGateBlock> WIRE_GATE =
            BLOCKS.register("wire_gate", () -> new WireGateBlock(wireProps()));

    public static final DeferredBlock<ConstantValueBlock> CONSTANT_VALUE =
            BLOCKS.register("constant_value", () -> new ConstantValueBlock(wireProps()));

    public static final DeferredBlock<WireButtonBlock> WIRE_BUTTON =
            BLOCKS.register("wire_button", () -> new WireButtonBlock(wireProps()));

    public static final DeferredBlock<WireIndicatorBlock> WIRE_INDICATOR =
            BLOCKS.register("wire_indicator", () -> new WireIndicatorBlock(wireProps()));

    public static final DeferredBlock<RedstoneBridgeBlock> REDSTONE_BRIDGE =
            BLOCKS.register("redstone_bridge", () -> new RedstoneBridgeBlock(wireProps()));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }
}
