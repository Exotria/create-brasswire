package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.punchcard.PunchcardDuplicateRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Custom recipe serializers registered by Create: Brasswire.
 */
public final class ModRecipeSerializers {

    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, CreateBrasswire.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<PunchcardDuplicateRecipe>> PUNCHCARD_DUPLICATE =
            RECIPE_SERIALIZERS.register("punchcard_duplicate",
                    () -> new SimpleCraftingRecipeSerializer<>(PunchcardDuplicateRecipe::new));

    private ModRecipeSerializers() {}

    public static void register(IEventBus modBus) {
        RECIPE_SERIALIZERS.register(modBus);
    }
}
