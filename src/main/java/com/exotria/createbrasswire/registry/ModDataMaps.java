package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.ShipyardGlueFluidSpec;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.ThrusterFuelSpec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * NeoForge Data Maps ({@code "replace": false} by default) allowing modpacks to extend
 * Create: Brasswire's fluid fuels and pressurized shipyard glue liquids via datapacks and
 * {@code /reload} without touching Java code.
 */
public final class ModDataMaps {

    public static final Codec<ThrusterFuelSpec> THRUSTER_FUEL_CODEC = RecordCodecBuilder.create(inst -> inst.group(
            Codec.DOUBLE.optionalFieldOf("thrust_multiplier", 1.0).forGetter(ThrusterFuelSpec::thrustMultiplier),
            Codec.DOUBLE.optionalFieldOf("burn_mb_per_tick", 1.0).forGetter(ThrusterFuelSpec::burnMbPerTick),
            Codec.STRING.optionalFieldOf("label", "Fuel").forGetter(ThrusterFuelSpec::label)
    ).apply(inst, ThrusterFuelSpec::new));

    public static final Codec<ShipyardGlueFluidSpec> SHIPYARD_GLUE_FLUID_CODEC = RecordCodecBuilder.create(inst -> inst.group(
            Codec.STRING.optionalFieldOf("glue_kind", "SUPER").forGetter(ShipyardGlueFluidSpec::glueKind),
            Codec.INT.optionalFieldOf("mb_per_block", 15).forGetter(ShipyardGlueFluidSpec::mbPerBlock)
    ).apply(inst, ShipyardGlueFluidSpec::new));

    /** Fluid Data Map at {@code data/<ns>/data_maps/fluid/thruster_fuels.json}. */
    public static final DataMapType<Fluid, ThrusterFuelSpec> THRUSTER_FUELS =
            DataMapType.builder(
                    ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "thruster_fuels"),
                    Registries.FLUID,
                    THRUSTER_FUEL_CODEC
            ).synced(THRUSTER_FUEL_CODEC, false).build();

    /** Fluid Data Map at {@code data/<ns>/data_maps/fluid/shipyard_glue_fluids.json}. */
    public static final DataMapType<Fluid, ShipyardGlueFluidSpec> SHIPYARD_GLUE_FLUIDS =
            DataMapType.builder(
                    ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "shipyard_glue_fluids"),
                    Registries.FLUID,
                    SHIPYARD_GLUE_FLUID_CODEC
            ).synced(SHIPYARD_GLUE_FLUID_CODEC, false).build();

    private ModDataMaps() {}

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(THRUSTER_FUELS);
        event.register(SHIPYARD_GLUE_FLUIDS);
    }
}
