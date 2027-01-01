package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipMagazineMath;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import javax.annotation.Nullable;

/**
 * Server-authoritative helper managing the Brass Toolgun's internal Blank Chip magazine
 * (stored in {@link ModDataComponents#TOOL_MAGAZINE} as {@link ItemContainerContents}):
 * <ul>
 *     <li>Slots {@code 0..2}: Tier 1 Blank Brass Chips (up to 192)</li>
 *     <li>Slots {@code 3..5}: Tier 2 Blank Electron Chips (up to 192)</li>
 *     <li>Slots {@code 6..8}: Tier 3 Blank Precision Chips (up to 192)</li>
 *     <li>Slots {@code 9..11}: Overflow stash for 3 preserved/configured chips</li>
 * </ul>
 */
public final class ToolgunMagazine {

    public enum ReclaimDestination {
        MAGAZINE,
        INVENTORY,
        DROPPED
    }

    private ToolgunMagazine() {}

    public static Item blankChipItem(ChipTier tier) {
        return switch (tier) {
            case TIER_1 -> ModItems.BLANK_BRASS_CHIP.get();
            case TIER_2 -> ModItems.BLANK_ELECTRON_CHIP.get();
            case TIER_3 -> ModItems.BLANK_PRECISION_CHIP.get();
        };
    }

    @Nullable
    public static ChipTier tierOfBlankStack(ItemStack stack) {
        if (stack != null && !stack.isEmpty() && stack.getItem() instanceof BlankChipItem blank) {
            return blank.getTier();
        }
        return null;
    }

    public static NonNullList<ItemStack> readSlots(ItemStack tool) {
        NonNullList<ItemStack> slots = NonNullList.withSize(ChipMagazineMath.TOTAL_MAGAZINE_SLOTS, ItemStack.EMPTY);
        if (tool == null || tool.isEmpty()) {
            return slots;
        }
        ItemContainerContents contents = tool.getOrDefault(ModDataComponents.TOOL_MAGAZINE.get(), ItemContainerContents.EMPTY);
        int count = Math.min(slots.size(), contents.getSlots());
        for (int i = 0; i < count; i++) {
            slots.set(i, contents.getStackInSlot(i).copy());
        }
        return slots;
    }

    public static void writeSlots(ItemStack tool, NonNullList<ItemStack> slots) {
        if (tool == null || tool.isEmpty()) {
            return;
        }
        boolean anyNonEmpty = false;
        for (ItemStack s : slots) {
            if (!s.isEmpty()) {
                anyNonEmpty = true;
                break;
            }
        }
        if (!anyNonEmpty) {
            tool.remove(ModDataComponents.TOOL_MAGAZINE.get());
        } else {
            tool.set(ModDataComponents.TOOL_MAGAZINE.get(), ItemContainerContents.fromItems(slots));
        }
    }

    /** Count of Blank Chips of {@code tier} stored inside the Toolgun's internal magazine. */
    public static int getTierCount(ItemStack tool, ChipTier tier) {
        if (tool == null || tool.isEmpty() || tier == null) {
            return 0;
        }
        ItemContainerContents contents = tool.getOrDefault(ModDataComponents.TOOL_MAGAZINE.get(), ItemContainerContents.EMPTY);
        int start = ChipMagazineMath.tierSlotStart(tier);
        int end = Math.min(contents.getSlots(), ChipMagazineMath.tierSlotEndExclusive(tier));
        Item expected = blankChipItem(tier);
        int total = 0;
        for (int i = start; i < end; i++) {
            ItemStack s = contents.getStackInSlot(i);
            if (!s.isEmpty() && s.is(expected)) {
                total += s.getCount();
            }
        }
        return total;
    }

    /** Count of Blank Chips of {@code tier} loose in the player's inventory. */
    public static int getInventoryTierCount(Player player, ChipTier tier) {
        if (player == null || tier == null) {
            return 0;
        }
        Item expected = blankChipItem(tier);
        int total = 0;
        for (ItemStack s : player.getInventory().items) {
            if (!s.isEmpty() && s.is(expected)) {
                total += s.getCount();
            }
        }
        ItemStack off = player.getOffhandItem();
        if (!off.isEmpty() && off.is(expected)) {
            total += off.getCount();
        }
        return total;
    }

    /** Combined Blank Chip count across the Toolgun's magazine plus player inventory. */
    public static int getTotalAvailableCount(Player player, ItemStack tool, ChipTier tier) {
        return getTierCount(tool, tier) + getInventoryTierCount(player, tier);
    }

    /**
     * Consumes 1 Blank Chip of {@code tier}: free in Creative, otherwise draws from the Toolgun's
     * internal magazine first and falls back to the player's inventory.
     */
    public static boolean consumeBlankChip(Player player, ItemStack tool, ChipTier tier) {
        if (player != null && player.getAbilities().instabuild) {
            return true;
        }
        if (tier == null) {
            return false;
        }
        Item expected = blankChipItem(tier);

        // 1. Pull from Toolgun magazine first
        NonNullList<ItemStack> slots = readSlots(tool);
        int start = ChipMagazineMath.tierSlotStart(tier);
        int end = ChipMagazineMath.tierSlotEndExclusive(tier);
        for (int i = end - 1; i >= start; i--) {
            ItemStack s = slots.get(i);
            if (!s.isEmpty() && s.is(expected)) {
                s.shrink(1);
                if (s.isEmpty()) {
                    slots.set(i, ItemStack.EMPTY);
                }
                writeSlots(tool, slots);
                return true;
            }
        }

        // 2. Fallback to player inventory
        if (player != null) {
            for (int i = 0; i < player.getInventory().items.size(); i++) {
                ItemStack invStack = player.getInventory().items.get(i);
                if (!invStack.isEmpty() && invStack.is(expected)) {
                    invStack.shrink(1);
                    if (invStack.isEmpty()) {
                        player.getInventory().items.set(i, ItemStack.EMPTY);
                    }
                    return true;
                }
            }
            ItemStack off = player.getOffhandItem();
            if (!off.isEmpty() && off.is(expected)) {
                off.shrink(1);
                return true;
            }
        }
        return false;
    }

    /**
     * Inserts up to {@code count} Blank Chips of {@code tier} into the Toolgun magazine.
     * Returns the leftover count that could not fit.
     */
    public static int insertBlankChip(ItemStack tool, ChipTier tier, int count) {
        if (tool == null || tool.isEmpty() || tier == null || count <= 0) {
            return Math.max(0, count);
        }
        Item expected = blankChipItem(tier);
        int maxStack = expected.getDefaultMaxStackSize();
        NonNullList<ItemStack> slots = readSlots(tool);
        int start = ChipMagazineMath.tierSlotStart(tier);
        int end = ChipMagazineMath.tierSlotEndExclusive(tier);
        int remaining = count;

        // Pass 1: top off existing partial stacks
        for (int i = start; i < end && remaining > 0; i++) {
            ItemStack s = slots.get(i);
            if (!s.isEmpty() && s.is(expected) && s.getCount() < maxStack) {
                int add = Math.min(remaining, maxStack - s.getCount());
                s.grow(add);
                remaining -= add;
            }
        }
        // Pass 2: fill empty slots for this tier
        for (int i = start; i < end && remaining > 0; i++) {
            if (slots.get(i).isEmpty()) {
                int add = Math.min(remaining, maxStack);
                slots.set(i, new ItemStack(expected, add));
                remaining -= add;
            }
        }
        if (remaining != count) {
            writeSlots(tool, slots);
        }
        return remaining;
    }

    /**
     * Smart Reclaim destination: inserts 1 reclaimed Blank Chip into the Toolgun magazine first,
     * falling back to player inventory, then dropping at the player's feet if both are full.
     */
    public static ReclaimDestination reclaimBlankChip(Player player, ItemStack tool, ChipTier tier) {
        if (insertBlankChip(tool, tier, 1) == 0) {
            return ReclaimDestination.MAGAZINE;
        }
        ItemStack chip = new ItemStack(blankChipItem(tier), 1);
        if (player != null && player.getInventory().add(chip)) {
            return ReclaimDestination.INVENTORY;
        }
        if (player != null) {
            player.drop(chip, false);
        }
        return ReclaimDestination.DROPPED;
    }

    /** Pulls all loose Blank Chips (T1/T2/T3) from the player's main inventory into the magazine. */
    public static int loadAllFromInventory(Player player, ItemStack tool) {
        if (player == null || tool == null || tool.isEmpty()) {
            return 0;
        }
        int moved = 0;
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            ItemStack invStack = player.getInventory().items.get(i);
            ChipTier tier = tierOfBlankStack(invStack);
            if (tier == null) {
                continue;
            }
            int before = invStack.getCount();
            int leftover = insertBlankChip(tool, tier, before);
            int inserted = before - leftover;
            if (inserted > 0) {
                moved += inserted;
                if (leftover <= 0) {
                    player.getInventory().items.set(i, ItemStack.EMPTY);
                } else {
                    invStack.setCount(leftover);
                }
            }
        }
        return moved;
    }

    /** Extracts up to 1 stack (64) of {@code tier} Blank Chips from the magazine back into inventory. */
    public static int unloadTierToInventory(Player player, ItemStack tool, ChipTier tier) {
        if (player == null || tool == null || tool.isEmpty() || tier == null) {
            return 0;
        }
        Item expected = blankChipItem(tier);
        NonNullList<ItemStack> slots = readSlots(tool);
        int start = ChipMagazineMath.tierSlotStart(tier);
        int end = ChipMagazineMath.tierSlotEndExclusive(tier);
        int budget = expected.getDefaultMaxStackSize();
        int extracted = 0;

        for (int i = end - 1; i >= start && budget > 0; i--) {
            ItemStack s = slots.get(i);
            if (!s.isEmpty() && s.is(expected)) {
                int take = Math.min(budget, s.getCount());
                ItemStack out = new ItemStack(expected, take);
                if (!player.getInventory().add(out)) {
                    int placed = take - out.getCount();
                    if (placed > 0) {
                        s.shrink(placed);
                        if (s.isEmpty()) {
                            slots.set(i, ItemStack.EMPTY);
                        }
                        extracted += placed;
                    }
                    break;
                }
                s.shrink(take);
                if (s.isEmpty()) {
                    slots.set(i, ItemStack.EMPTY);
                }
                extracted += take;
                budget -= take;
            }
        }
        if (extracted > 0) {
            writeSlots(tool, slots);
        }
        return extracted;
    }

    public static ItemStack getOverflowStack(ItemStack tool, int overflowIdx) {
        if (overflowIdx < 0 || overflowIdx >= ChipMagazineMath.OVERFLOW_SLOT_COUNT) {
            return ItemStack.EMPTY;
        }
        NonNullList<ItemStack> slots = readSlots(tool);
        return slots.get(ChipMagazineMath.OVERFLOW_SLOT_START + overflowIdx);
    }

    /** Stashes a preserved/configured chip stack into the first empty overflow slot (0..2). */
    public static boolean stashOverflow(ItemStack tool, ItemStack stack) {
        if (tool == null || tool.isEmpty() || stack == null || stack.isEmpty()) {
            return false;
        }
        NonNullList<ItemStack> slots = readSlots(tool);
        for (int i = 0; i < ChipMagazineMath.OVERFLOW_SLOT_COUNT; i++) {
            int slotIdx = ChipMagazineMath.OVERFLOW_SLOT_START + i;
            if (slots.get(slotIdx).isEmpty()) {
                slots.set(slotIdx, stack.copy());
                writeSlots(tool, slots);
                return true;
            }
        }
        return false;
    }

    /** Moves an overflow preserved chip back into the player's inventory (or drops if full). */
    public static boolean takeOverflowToInventory(Player player, ItemStack tool, int overflowIdx) {
        if (player == null || overflowIdx < 0 || overflowIdx >= ChipMagazineMath.OVERFLOW_SLOT_COUNT) {
            return false;
        }
        int slotIdx = ChipMagazineMath.OVERFLOW_SLOT_START + overflowIdx;
        NonNullList<ItemStack> slots = readSlots(tool);
        ItemStack stack = slots.get(slotIdx);
        if (stack.isEmpty()) {
            return false;
        }
        slots.set(slotIdx, ItemStack.EMPTY);
        writeSlots(tool, slots);
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        return true;
    }

    /**
     * Resolves which Blank Chip {@link ChipTier} a preserved or crafted 3x3 chip item wipes back into,
     * or {@code null} if the stack is not a wipeable 3x3 chip.
     */
    @Nullable
    public static ChipTier wipeStackToBlankTier(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        String itemPath = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        SavedChipData saved = stack.get(ModDataComponents.SAVED_CHIP_CONFIG.get());
        String savedEntry = saved != null ? saved.entryId() : "";
        return ChipCatalog.tierForChipItemPath(itemPath, savedEntry);
    }

    /**
     * Wipes a preserved chip in an overflow slot back into Blank Chip(s) of its tier inside the magazine
     * (falling back to player inventory if the magazine tier is full).
     */
    @Nullable
    public static ChipTier wipeOverflowSlot(Player player, ItemStack tool, int overflowIdx) {
        if (overflowIdx < 0 || overflowIdx >= ChipMagazineMath.OVERFLOW_SLOT_COUNT) {
            return null;
        }
        int slotIdx = ChipMagazineMath.OVERFLOW_SLOT_START + overflowIdx;
        NonNullList<ItemStack> slots = readSlots(tool);
        ItemStack stack = slots.get(slotIdx);
        ChipTier tier = wipeStackToBlankTier(stack);
        if (tier == null) {
            return null;
        }
        int count = stack.getCount();
        slots.set(slotIdx, ItemStack.EMPTY);
        writeSlots(tool, slots);
        int leftover = insertBlankChip(tool, tier, count);
        if (leftover > 0 && player != null) {
            ItemStack rem = new ItemStack(blankChipItem(tier), leftover);
            if (!player.getInventory().add(rem)) {
                player.drop(rem, false);
            }
        }
        return tier;
    }
}
