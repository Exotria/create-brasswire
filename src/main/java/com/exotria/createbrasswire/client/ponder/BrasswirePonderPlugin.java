package com.exotria.createbrasswire.client.ponder;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.registry.ModBlocks;
import com.exotria.createbrasswire.registry.ModItems;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

/**
 * Priority 5C Create Ponder plugin registering Brasswire's 3 concise interactive tutorials:
 * <ol>
 *   <li><b>3×3 Panels, Dynamo &amp; Wiring Basics</b> ({@code panels_dynamo_basics})</li>
 *   <li><b>Cockpit Flight Loop</b> ({@code cockpit_flight_loop})</li>
 *   <li><b>Master Screen Spanning</b> ({@code master_screen_spanning})</li>
 * </ol>
 */
public final class BrasswirePonderPlugin implements PonderPlugin {

    public static final ResourceLocation TAG_BRASSWIRE =
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "brasswire_basics");

    public static final String SCENE_PANELS_DYNAMO = "panels_dynamo_basics";
    public static final String SCENE_COCKPIT_FLIGHT = "cockpit_flight_loop";
    public static final String SCENE_SCREEN_SPANNING = "master_screen_spanning";

    @Override
    public String getModId() {
        return CreateBrasswire.MOD_ID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        // 1) 3x3 Panels, Dynamo & Wiring Basics
        helper.forComponents(
                        ModItems.WIRING_TOOL.getId(),
                        ModBlocks.WIRE_GATE.getId(),
                        ModBlocks.HARMONIC_DYNAMO.getId()
                )
                .addStoryBoard(SCENE_PANELS_DYNAMO, BrasswirePonderScenes::panelsDynamoBasics, TAG_BRASSWIRE);

        // 2) Cockpit Flight Loop (Pod Controller + GPS + Thrusters)
        helper.forComponents(
                        ModBlocks.BUCKET_SEAT.getId(),
                        ModBlocks.BRASS_LINEAR_THRUSTER.getId(),
                        ModBlocks.BRASS_VECTOR_THRUSTER.getId(),
                        ModBlocks.BRASS_FLYWHEEL_GYRO.getId()
                )
                .addStoryBoard(SCENE_COCKPIT_FLIGHT, BrasswirePonderScenes::cockpitFlightLoop, TAG_BRASSWIRE);

        // 3) Master Screen Spanning (auto-expansion, scale modes & Touchscreen pass-through)
        helper.forComponents(
                        ModBlocks.WIRE_SCREEN.getId(),
                        ModBlocks.WIRE_TOUCHSCREEN.getId()
                )
                .addStoryBoard(SCENE_SCREEN_SPANNING, BrasswirePonderScenes::masterScreenSpanning, TAG_BRASSWIRE);
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        helper.registerTag(TAG_BRASSWIRE)
                .addToIndex()
                .item(ModItems.WIRING_TOOL.get(), true, false)
                .title("Create: Brasswire")
                .description("Analog brass wiring, 3×3 micro-chip boards, Harmonic Dynamos, flight loops & spanned screens.")
                .register();

        helper.addToTag(TAG_BRASSWIRE)
                .add(ModItems.WIRING_TOOL.getId())
                .add(ModBlocks.WIRE_GATE.getId())
                .add(ModBlocks.HARMONIC_DYNAMO.getId())
                .add(ModBlocks.BUCKET_SEAT.getId())
                .add(ModBlocks.BRASS_LINEAR_THRUSTER.getId())
                .add(ModBlocks.WIRE_SCREEN.getId())
                .add(ModBlocks.WIRE_TOUCHSCREEN.getId());
    }
}
