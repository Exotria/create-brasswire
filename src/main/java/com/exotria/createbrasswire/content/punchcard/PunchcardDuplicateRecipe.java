package com.exotria.createbrasswire.content.punchcard;

import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.registry.ModRecipeSerializers;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Custom crafting recipe supporting:
 * <ol>
 *     <li><b>Duplication:</b> 1 Punched/Macro card + 1 Blank card of the same item type → copies
 *         the data onto the blank card while returning the original master card in the grid.</li>
 *     <li><b>Stripe Dyeing:</b> 1 Punchcard (any state) + 1 vanilla Dye → recolors the edge stripe.</li>
 * </ol>
 */
public class PunchcardDuplicateRecipe extends CustomRecipe {

    public PunchcardDuplicateRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        ItemStack cardA = ItemStack.EMPTY;
        ItemStack cardB = ItemStack.EMPTY;
        ItemStack dye = ItemStack.EMPTY;
        int nonEmpty = 0;

        for (int i = 0; i < input.size(); i++) {
            ItemStack st = input.getItem(i);
            if (st.isEmpty()) {
                continue;
            }
            nonEmpty++;
            if (st.getItem() instanceof BrassPunchcardItem) {
                if (cardA.isEmpty()) {
                    cardA = st;
                } else if (cardB.isEmpty()) {
                    cardB = st;
                } else {
                    return false;
                }
            } else if (st.getItem() instanceof DyeItem) {
                if (dye.isEmpty()) {
                    dye = st;
                } else {
                    return false;
                }
            } else {
                return false;
            }
        }
        if (nonEmpty != 2) {
            return false;
        }
        // Case 1: Dye stripe recolor
        if (!cardA.isEmpty() && !dye.isEmpty()) {
            return true;
        }
        // Case 2: Duplication (1 stamped ROM + 1 blank of same item type)
        if (!cardA.isEmpty() && !cardB.isEmpty() && cardA.getItem() == cardB.getItem()) {
            boolean aStamped = BrassPunchcardItem.getCardData(cardA).isStampedRom();
            boolean bStamped = BrassPunchcardItem.getCardData(cardB).isStampedRom();
            boolean aBlank = BrassPunchcardItem.getCardData(cardA).isBlank();
            boolean bBlank = BrassPunchcardItem.getCardData(cardB).isBlank();
            return (aStamped && bBlank) || (bStamped && aBlank);
        }
        return false;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack cardA = ItemStack.EMPTY;
        ItemStack cardB = ItemStack.EMPTY;
        ItemStack dye = ItemStack.EMPTY;

        for (int i = 0; i < input.size(); i++) {
            ItemStack st = input.getItem(i);
            if (st.isEmpty()) {
                continue;
            }
            if (st.getItem() instanceof BrassPunchcardItem) {
                if (cardA.isEmpty()) cardA = st;
                else cardB = st;
            } else if (st.getItem() instanceof DyeItem) {
                dye = st;
            }
        }

        if (!cardA.isEmpty() && dye.getItem() instanceof DyeItem dyeItem) {
            ItemStack out = cardA.copyWithCount(1);
            PunchcardData next = BrassPunchcardItem.getCardData(out)
                    .withStripeColor(dyeItem.getDyeColor().getTextureDiffuseColor());
            BrassPunchcardItem.setCardData(out, next);
            return out;
        }

        if (!cardA.isEmpty() && !cardB.isEmpty()) {
            ItemStack master = BrassPunchcardItem.getCardData(cardA).isStampedRom() ? cardA : cardB;
            return master.copyWithCount(1);
        }
        return ItemStack.EMPTY;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        boolean hasDye = false;
        for (int i = 0; i < input.size(); i++) {
            if (input.getItem(i).getItem() instanceof DyeItem) {
                hasDye = true;
                break;
            }
        }
        if (hasDye) {
            return remaining;
        }
        // Leave the stamped master card in the grid during duplication
        for (int i = 0; i < input.size(); i++) {
            ItemStack st = input.getItem(i);
            if (st.getItem() instanceof BrassPunchcardItem && BrassPunchcardItem.getCardData(st).isStampedRom()) {
                remaining.set(i, st.copyWithCount(1));
                break;
            }
        }
        return remaining;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeSerializers.PUNCHCARD_DUPLICATE.get();
    }
}
