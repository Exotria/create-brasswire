package com.exotria.createbrasswire.compat.create;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.create.contraption.BrasswireMovementBehaviour;
import com.exotria.createbrasswire.compat.create.contraption.BrasswireMovingInteractionBehaviour;
import com.exotria.createbrasswire.registry.ModBlocks;
import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.api.behaviour.display.DisplayTarget;
import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.api.registry.CreateRegistries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers Create 6.0 Display Source/Target types, moving Contraption {@link MovementBehaviour}s,
 * and {@link MovingInteractionBehaviour}s for Create: Brasswire blocks.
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
            // Phase 2: Display Links
            DisplayTarget.BY_BLOCK.register(ModBlocks.WIRE_DISPLAY_TARGET.get(), WIRE_DISPLAY_TARGET.get());
            DisplaySource.BY_BLOCK.add(ModBlocks.WIRE_DISPLAY_SOURCE.get(), WIRE_DISPLAY_SOURCE.get());

            // Phase 3: Moving Create Contraption actors
            MovementBehaviour.REGISTRY.register(ModBlocks.WIRE_GATE.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.CONSTANT_VALUE.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.WIRE_BUTTON.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.WIRE_INDICATOR.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.REDSTONE_BRIDGE.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.WIRE_DISPLAY_TARGET.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.WIRE_DISPLAY_SOURCE.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.WIRE_REDSTONE_LINK.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.WIRE_LOGISTICS_BRIDGE.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.NETWORK_STOCK_LINK.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.SABLE_VEHICLE_SENSOR.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.WIRE_SCREEN.get(), BrasswireMovementBehaviour.INSTANCE);
            MovementBehaviour.REGISTRY.register(ModBlocks.WIRE_TOUCHSCREEN.get(), BrasswireMovementBehaviour.INSTANCE);
            com.exotria.createbrasswire.api.StockBackendRegistry.register(new CreateLogisticsStockBackend());

            // Live button presses on moving contraptions
            MovingInteractionBehaviour.REGISTRY.register(ModBlocks.WIRE_GATE.get(), BrasswireMovingInteractionBehaviour.INSTANCE);
            MovingInteractionBehaviour.REGISTRY.register(ModBlocks.WIRE_BUTTON.get(), BrasswireMovingInteractionBehaviour.INSTANCE);

            // Priority 3: Custom Stylish Seats (Create contraption parity)
            var seatMove = new com.simibubi.create.content.contraptions.actors.seat.SeatMovementBehaviour();
            var seatInteract = new com.simibubi.create.content.contraptions.actors.seat.SeatInteractionBehaviour();
            for (var seatBlock : new net.minecraft.world.level.block.Block[]{
                    ModBlocks.CLAWFOOT_BATHTUB.get(),
                    ModBlocks.BRASS_CONTAINMENT_POD.get(),
                    ModBlocks.AVIATOR_CAPTAIN_CHAIR.get(),
                    ModBlocks.BUCKET_SEAT.get()
            }) {
                MovementBehaviour.REGISTRY.register(seatBlock, seatMove);
                MovingInteractionBehaviour.REGISTRY.register(seatBlock, seatInteract);
            }

            // Priority 3: Harmonic Dynamo & Resonant Mill kinetic stress impacts
            com.simibubi.create.api.stress.BlockStressValues.IMPACTS.register(
                    ModBlocks.HARMONIC_DYNAMO.get(),
                    () -> com.exotria.createbrasswire.config.BrasswireConfig.SERVER_SPEC.isLoaded()
                            ? com.exotria.createbrasswire.config.BrasswireConfig.SERVER.dynamoStressImpact.get()
                            : 4.0
            );
            com.simibubi.create.api.stress.BlockStressValues.IMPACTS.register(
                    ModBlocks.RESONANT_MILL.get(),
                    () -> 4.0
            );
        });
    }
}
