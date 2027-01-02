package com.exotria.createbrasswire.compat.create;

import com.exotria.createbrasswire.content.logistics.ManifestRecipeSeeder.SeedResult;
import com.exotria.createbrasswire.core.logistics.CompiledManifestData.ManifestRow;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.equipment.clipboard.ClipboardEntry;
import com.simibubi.create.content.schematics.SchematicItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Soft-compat isolated edit-time manifest seeder for Create 6.0 Clipboards, Filters, and
 * Schematics. Only invoked when {@code ModList.get().isLoaded("create")}.
 */
public final class CreateManifestSeeder {

    private CreateManifestSeeder() {}

    @Nullable
    public static SeedResult tryExtractCreateSeed(@Nullable Level level, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        // 1. Create Clipboard
        if (stack.has(AllDataComponents.CLIPBOARD_CONTENT)) {
            List<List<ClipboardEntry>> pages = ClipboardEntry.readAll(stack);
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (List<ClipboardEntry> page : pages) {
                for (ClipboardEntry entry : page) {
                    if (entry != null && entry.icon != null && !entry.icon.isEmpty()) {
                        String id = BuiltInRegistries.ITEM.getKey(entry.icon.getItem()).toString();
                        int qty = Math.max(1, entry.itemAmount);
                        counts.merge(id, qty, Integer::sum);
                    }
                }
            }
            if (!counts.isEmpty()) {
                return buildSeed(stack.getHoverName().getString(), counts);
            }
        }

        // 2. Create Filter / List Filter
        if (stack.has(AllDataComponents.FILTER_ITEMS)) {
            ItemContainerContents contents = stack.get(AllDataComponents.FILTER_ITEMS);
            if (contents != null) {
                Map<String, Integer> counts = new LinkedHashMap<>();
                for (ItemStack itemStack : contents.nonEmptyItems()) {
                    if (!itemStack.isEmpty()) {
                        String id = BuiltInRegistries.ITEM.getKey(itemStack.getItem()).toString();
                        counts.merge(id, Math.max(1, itemStack.getCount()), Integer::sum);
                    }
                }
                if (!counts.isEmpty()) {
                    return buildSeed(stack.getHoverName().getString(), counts);
                }
            }
        }

        // 3. Create Schematic (.nbt file loaded via SchematicItem)
        if (stack.getItem() instanceof SchematicItem && stack.has(AllDataComponents.SCHEMATIC_FILE)) {
            if (level == null) {
                return null;
            }
            StructureTemplate template = SchematicItem.loadSchematic(level, stack);
            if (template != null) {
                CompoundTag raw = template.save(new CompoundTag());
                if (raw.contains("palette", Tag.TAG_LIST) && raw.contains("blocks", Tag.TAG_LIST)) {
                    ListTag palette = raw.getList("palette", Tag.TAG_COMPOUND);
                    ListTag blocks = raw.getList("blocks", Tag.TAG_COMPOUND);
                    List<Item> paletteItems = new ArrayList<>(palette.size());
                    for (int i = 0; i < palette.size(); i++) {
                        String blockName = palette.getCompound(i).getString("Name");
                        ResourceLocation rl = ResourceLocation.tryParse(blockName);
                        Block block = rl != null ? BuiltInRegistries.BLOCK.getOptional(rl).orElse(null) : null;
                        paletteItems.add(block != null ? block.asItem() : Items.AIR);
                    }
                    Map<String, Integer> counts = new LinkedHashMap<>();
                    for (int i = 0; i < blocks.size(); i++) {
                        int stateIdx = blocks.getCompound(i).getInt("state");
                        if (stateIdx >= 0 && stateIdx < paletteItems.size()) {
                            Item item = paletteItems.get(stateIdx);
                            if (item != null && item != Items.AIR) {
                                String id = BuiltInRegistries.ITEM.getKey(item).toString();
                                counts.merge(id, 1, Integer::sum);
                            }
                        }
                    }
                    if (!counts.isEmpty()) {
                        String title = stack.get(AllDataComponents.SCHEMATIC_FILE);
                        if (title == null || title.isBlank()) {
                            title = stack.getHoverName().getString();
                        }
                        return buildSeed(title, counts);
                    }
                }
            }
        }
        return null;
    }

    private static SeedResult buildSeed(String title, Map<String, Integer> counts) {
        List<ManifestRow> rows = new ArrayList<>(counts.size());
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            rows.add(new ManifestRow(MatchSpec.ofItem(e.getKey()), e.getValue()));
        }
        return new SeedResult(title == null ? "" : title, rows);
    }
}
