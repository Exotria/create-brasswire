package com.exotria.createbrasswire.content.screen;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * Full-face panel {@link BlockItem} (used for {@link WireScreenBlock}) with shared
 * Shift-expandable Brasswire tooltips.
 */
public class WirePanelBlockItem extends BlockItem {

    public WirePanelBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        BrasswireItemDocs.appendItemTooltip(this, tooltipComponents);
    }
}
