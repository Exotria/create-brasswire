package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic;
import com.exotria.createbrasswire.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Portable magnetic-field storage cell charged strictly inside a Harmonic Dynamo operating
 * in its locked <b>Pure Field</b> state.
 */
public class ResonantCapacitorItem extends Item {

    public ResonantCapacitorItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    public static int getCharge(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        Integer raw = stack.get(ModDataComponents.RESONANT_CHARGE.get());
        if (raw == null) {
            return 0;
        }
        return Math.max(0, Math.min(HarmonicDynamoLogic.CAPACITOR_MAX_CHARGE, raw));
    }

    public static void setCharge(ItemStack stack, int charge) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        int clamped = Math.max(0, Math.min(HarmonicDynamoLogic.CAPACITOR_MAX_CHARGE, charge));
        if (clamped == 0) {
            stack.remove(ModDataComponents.RESONANT_CHARGE.get());
        } else {
            stack.set(ModDataComponents.RESONANT_CHARGE.get(), clamped);
        }
    }

    public static boolean isFull(ItemStack stack) {
        return getCharge(stack) >= HarmonicDynamoLogic.CAPACITOR_MAX_CHARGE;
    }

    public static double getChargeFraction(ItemStack stack) {
        return (double) getCharge(stack) / HarmonicDynamoLogic.CAPACITOR_MAX_CHARGE;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return getCharge(stack) > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round((float) getCharge(stack) * 13.0f / HarmonicDynamoLogic.CAPACITOR_MAX_CHARGE);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        float frac = (float) getChargeFraction(stack);
        // Amber while charging → crisp Emerald when fully charged
        return Mth.hsvToRgb(0.11f + frac * 0.30f, 0.85f, 0.95f);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return isFull(stack) || super.isFoil(stack);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        int charge = getCharge(stack);
        int pct = Math.round(charge * 100.0f / HarmonicDynamoLogic.CAPACITOR_MAX_CHARGE);
        ChatFormatting color = isFull(stack)
                ? ChatFormatting.GREEN
                : (charge > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY);
        tooltipComponents.add(Component.translatable(
                "tooltip.create_brasswire.resonant_capacitor.charge",
                pct, charge, HarmonicDynamoLogic.CAPACITOR_MAX_CHARGE
        ).withStyle(color));
        BrasswireItemDocs.appendItemTooltip(this, tooltipComponents);
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
    }
}
