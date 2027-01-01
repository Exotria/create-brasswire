package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.tool.ChipTier;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Stackable Blank Chip substrate item (Tier 1 Brass, Tier 2 Electron, or Tier 3 Precision)
 * flashed on demand by the Brass Toolgun in {@code Chip Placer} mode and consumed in aggregate
 * by Create's Schematicannon.
 */
public class BlankChipItem extends Item {

    private final ChipTier tier;

    public BlankChipItem(ChipTier tier, Properties properties) {
        super(properties);
        this.tier = tier;
    }

    public ChipTier getTier() {
        return tier;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        tooltipComponents.add(Component.translatable(
                        "tooltip.create_brasswire.chip_tier_badge",
                        tier.shortBadge(),
                        Component.translatable(tier.itemTranslationKey()))
                .withStyle(Style.EMPTY.withColor(tier.accentRgb())));
        BrasswireItemDocs.appendItemTooltip(this, tooltipComponents);
    }
}
