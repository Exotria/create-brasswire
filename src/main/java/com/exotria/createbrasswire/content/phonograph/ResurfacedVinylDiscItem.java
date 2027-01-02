package com.exotria.createbrasswire.content.phonograph;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.phonograph.VinylRecordData;
import com.exotria.createbrasswire.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Locale;

/**
 * Polished analog recording vinyl disc storing up to 60 seconds of smooth 4-channel continuous
 * signal curves in {@link ModDataComponents#VINYL_RECORD_DATA}.
 */
public class ResurfacedVinylDiscItem extends Item {

    public ResurfacedVinylDiscItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    public static VinylRecordData getRecordData(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return VinylRecordData.BLANK;
        }
        VinylRecordData data = stack.get(ModDataComponents.VINYL_RECORD_DATA.get());
        return data != null ? data : VinylRecordData.BLANK;
    }

    public static void setRecordData(ItemStack stack, VinylRecordData data) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        stack.set(ModDataComponents.VINYL_RECORD_DATA.get(), data == null ? VinylRecordData.BLANK : data);
    }

    @Override
    public Component getName(ItemStack stack) {
        VinylRecordData data = getRecordData(stack);
        if (!data.title().isEmpty()) {
            return Component.literal(data.title());
        }
        return super.getName(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return !getRecordData(stack).isBlank();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        VinylRecordData data = getRecordData(stack);
        if (data.isBlank()) {
            tooltip.add(Component.translatable("tooltip.create_brasswire.resurfaced_vinyl_disc.blank")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                    "Recorded: %.1fs (%d keyframes, %d B)",
                    data.durationSeconds(), data.keyframeCount(), data.payloadBytes()))
                    .withStyle(ChatFormatting.AQUA));
        }
        BrasswireItemDocs.appendItemTooltip("resurfaced_vinyl_disc", tooltip);
    }
}
