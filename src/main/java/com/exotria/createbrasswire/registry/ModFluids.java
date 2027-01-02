package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Fluids registered by Create: Brasswire.
 *
 * <p>Currently provides lightweight {@code Liquid Slime / Mucilage} ({@code create_brasswire:liquid_slime},
 * tagged {@code #c:slime}) mixed in a Create Basin from Slimeballs + Water so pure Create packs can pipe
 * pressurized Super Glue into the {@code Wired Shipyard Glue Nozzle} without needing Tinkers' Construct.
 */
public final class ModFluids {

    public static final DeferredRegister<FluidType> FLUID_TYPES =
            DeferredRegister.create(NeoForgeRegistries.FLUID_TYPES, CreateBrasswire.MOD_ID);

    public static final DeferredRegister<Fluid> FLUIDS =
            DeferredRegister.create(Registries.FLUID, CreateBrasswire.MOD_ID);

    public static final DeferredHolder<FluidType, FluidType> LIQUID_SLIME_TYPE =
            FLUID_TYPES.register("liquid_slime", () -> new FluidType(FluidType.Properties.create()
                    .descriptionId("fluid.create_brasswire.liquid_slime")
                    .density(1400)
                    .viscosity(2400)
                    .temperature(295)
                    .canSwim(false)
                    .canDrown(true)
                    .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL_LAVA)
                    .sound(SoundActions.BUCKET_EMPTY, SoundEvents.SLIME_SQUISH)
            ));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUID_SLIME =
            FLUIDS.register("liquid_slime", () -> new BaseFlowingFluid.Source(liquidSlimeProperties()));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUID_SLIME_FLOWING =
            FLUIDS.register("liquid_slime_flowing", () -> new BaseFlowingFluid.Flowing(liquidSlimeProperties()));

    private static BaseFlowingFluid.Properties liquidSlimeProperties() {
        return new BaseFlowingFluid.Properties(
                LIQUID_SLIME_TYPE,
                LIQUID_SLIME,
                LIQUID_SLIME_FLOWING
        )
                .slopeFindDistance(3)
                .levelDecreasePerBlock(2)
                .tickRate(14)
                .explosionResistance(100.0f)
                .block(ModBlocks.LIQUID_SLIME)
                .bucket(ModItems.LIQUID_SLIME_BUCKET);
    }

    private ModFluids() {}

    public static void register(IEventBus modBus) {
        FLUID_TYPES.register(modBus);
        FLUIDS.register(modBus);
    }
}
