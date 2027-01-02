package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.sensor.GimbalBarrelLogic.BarrelKind;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Swappable Tier 3 utility / point-defense brass barrel that snaps directly into a
 * {@link BrassGimbalAimerBlock} wrist socket.
 */
public class GimbalBarrelItem extends Item {

    private final BarrelKind barrelKind;

    public GimbalBarrelItem(Properties properties, BarrelKind barrelKind) {
        super(properties);
        this.barrelKind = barrelKind;
    }

    public BarrelKind getBarrelKind() {
        return barrelKind;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BrasswireItemDocs.appendItemTooltip(barrelKind.itemId(), tooltip);
    }
}
