package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.compat.create.CreateManifestSeeder;
import com.exotria.createbrasswire.core.logistics.CompiledManifestData.ManifestRow;
import com.exotria.createbrasswire.core.logistics.ManifestLogic;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.IngredientRequirement;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.RecipeLookup;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.RecipeStep;
import com.exotria.createbrasswire.core.value.MatchSpec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Edit-time ONLY helper for seeding manifests from held items (including Create Clipboards,
 * Filters, and Schematics) and decomposing recipes 1 level inside {@code ManifestChipScreen}.
 *
 * <p>Never called during runtime evaluation or server polling — compiled manifests freeze flat
 * {@code {MatchSpec, targetCount}} rows into NBT / {@code DataComponents}.
 */
public final class ManifestRecipeSeeder {

    private static final int MAX_TAG_CANDIDATES = 16;

    public record SeedResult(String suggestedTitle, List<ManifestRow> rows) {
        public static final SeedResult EMPTY = new SeedResult("", List.of());

        public boolean isEmpty() {
            return rows == null || rows.isEmpty();
        }
    }

    private ManifestRecipeSeeder() {}

    public static RecipeLookup forLevel(@Nullable Level level) {
        if (level == null) {
            return id -> null;
        }
        return itemId -> lookupRecipe(level, itemId);
    }

    @Nullable
    private static RecipeStep lookupRecipe(Level level, String itemId) {
        ResourceLocation targetRl = ResourceLocation.tryParse(itemId);
        if (targetRl == null) {
            return null;
        }
        Item targetItem = BuiltInRegistries.ITEM.getOptional(targetRl).orElse(null);
        if (targetItem == null) {
            return null;
        }
        RecipeManager manager = level.getRecipeManager();
        for (RecipeHolder<CraftingRecipe> holder : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
            RecipeStep step = tryConvertRecipe(level, holder.value(), targetItem);
            if (step != null) {
                return step;
            }
        }
        for (RecipeHolder<SmeltingRecipe> holder : manager.getAllRecipesFor(RecipeType.SMELTING)) {
            RecipeStep step = tryConvertRecipe(level, holder.value(), targetItem);
            if (step != null) {
                return step;
            }
        }
        return null;
    }

    @Nullable
    private static RecipeStep tryConvertRecipe(Level level, Recipe<?> recipe, Item targetItem) {
        ItemStack result = recipe.getResultItem(level.registryAccess());
        if (result.isEmpty() || result.getItem() != targetItem) {
            return null;
        }
        List<Ingredient> ingredients = recipe.getIngredients();
        if (ingredients.isEmpty()) {
            return null;
        }
        Map<String, IngredientRequirement> merged = new LinkedHashMap<>();
        for (Ingredient ing : ingredients) {
            if (ing == null || ing.isEmpty()) {
                continue;
            }
            MatchSpec spec = MatchSpec.EMPTY;
            List<String> candidates = new ArrayList<>();
            Ingredient.Value[] values = ing.getValues();
            if (values.length == 1 && values[0] instanceof Ingredient.TagValue tv) {
                spec = MatchSpec.ofTag(tv.tag().location().toString());
            }
            for (ItemStack candidate : ing.getItems()) {
                if (candidate.isEmpty()) {
                    continue;
                }
                String candId = BuiltInRegistries.ITEM.getKey(candidate.getItem()).toString();
                if (!candidates.contains(candId) && candidates.size() < MAX_TAG_CANDIDATES) {
                    candidates.add(candId);
                }
            }
            if (spec.isEmpty()) {
                if (candidates.isEmpty()) {
                    continue;
                }
                spec = MatchSpec.ofItem(candidates.get(0));
            }
            String key = spec.kind().serializedName() + ":" + spec.id();
            IngredientRequirement existing = merged.get(key);
            if (existing != null) {
                List<String> union = new ArrayList<>(existing.tagCandidates());
                for (String c : candidates) {
                    if (!union.contains(c) && union.size() < MAX_TAG_CANDIDATES) {
                        union.add(c);
                    }
                }
                merged.put(key, new IngredientRequirement(existing.spec(), existing.count() + 1, union));
            } else {
                merged.put(key, new IngredientRequirement(spec, 1, candidates));
            }
        }
        if (merged.isEmpty()) {
            return null;
        }
        return new RecipeStep(Math.max(1, result.getCount()), List.copyOf(merged.values()));
    }

    public static List<String> resolveTagCandidates(String tagId) {
        if (tagId == null || tagId.isBlank()) {
            return List.of();
        }
        String clean = tagId.startsWith("#") ? tagId.substring(1).trim() : tagId.trim();
        ResourceLocation rl = ResourceLocation.tryParse(clean);
        if (rl == null) {
            return List.of();
        }
        TagKey<Item> tagKey = TagKey.create(Registries.ITEM, rl);
        var named = BuiltInRegistries.ITEM.getTag(tagKey).orElse(null);
        if (named == null) {
            return List.of();
        }
        List<String> ids = new ArrayList<>(Math.min(named.size(), MAX_TAG_CANDIDATES));
        for (Holder<Item> holder : named) {
            if (ids.size() >= MAX_TAG_CANDIDATES) {
                break;
            }
            ResourceLocation itemKey = holder.unwrapKey().map(k -> k.location()).orElse(null);
            if (itemKey != null) {
                ids.add(itemKey.toString());
            }
        }
        return List.copyOf(ids);
    }

    public static SeedResult extractFromItemStack(@Nullable Level level, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return SeedResult.EMPTY;
        }
        if (ModList.get().isLoaded("create")) {
            SeedResult createSeed = CreateManifestSeeder.tryExtractCreateSeed(level, stack);
            if (createSeed != null && !createSeed.isEmpty()) {
                return createSeed;
            }
        }
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return new SeedResult(
                stack.getHoverName().getString(),
                List.of(new ManifestRow(MatchSpec.ofItem(itemId), Math.max(1, stack.getCount())))
        );
    }

    /** Convenience check exposing whether a given level can decompose an item without runtime caching. */
    public static boolean hasRecipe(@Nullable Level level, String itemId) {
        return level != null && forLevel(level).findRecipe(itemId) != null;
    }

    /** Resolves concrete item candidates for a {@link MatchSpec}, keeping single items direct. */
    public static List<String> resolveDisplayCandidates(MatchSpec spec) {
        if (spec == null || spec.isEmpty()) {
            return List.of();
        }
        if (spec.isTag()) {
            return resolveTagCandidates(spec.id());
        }
        return List.of(spec.id());
    }

    /** Pure convenience alias matching {@link ManifestLogic.TreeNode} usage. */
    public static List<String> resolveCandidatesForTag(String tagId) {
        return resolveTagCandidates(tagId);
    }
}
