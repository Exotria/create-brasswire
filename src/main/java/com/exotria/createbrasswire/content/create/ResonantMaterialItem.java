package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Simple resonant material item with optional glint (used for Pristine Shards) and shared
 * Shift-expandable Brasswire tooltips.
 */
public class ResonantMaterialItem extends Item {

    private final boolean foil;

    public ResonantMaterialItem(Properties properties, boolean foil) {
        super(properties);
        this.foil = foil;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return foil || super.isFoil(stack);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        BrasswireItemDocs.appendItemTooltip(this, tooltipComponents);
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
    }
}
