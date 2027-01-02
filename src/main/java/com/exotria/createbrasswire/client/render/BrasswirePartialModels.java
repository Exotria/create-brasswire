package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.CreateBrasswire;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.resources.ResourceLocation;

/**
 * Flywheel {@link PartialModel} declarations for animated Brasswire sub-components.
 * Initialized during client mod construction so Flywheel bakes every partial model cleanly.
 */
public final class BrasswirePartialModels {

    public static final PartialModel PID_ERROR_NEEDLE = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "block/pid_error_needle")
    );

    public static final PartialModel HARMONIC_DYNAMO_ROTOR = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "block/harmonic_dynamo_rotor")
    );

    public static final PartialModel HARMONIC_DYNAMO_NEEDLE = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "block/harmonic_dynamo_needle")
    );

    public static final PartialModel RESONANT_MILL_COG = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "block/resonant_mill_cog")
    );

    public static final PartialModel PUNCHCARD_CAROUSEL_DRUM = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "block/punchcard_carousel_drum")
    );

    private BrasswirePartialModels() {}

    /**
     * Forces class initialization so static {@link PartialModel} instances register before model baking.
     */
    public static void init() {
        // Static initializers register with Flywheel's PartialModel registry.
    }
}
