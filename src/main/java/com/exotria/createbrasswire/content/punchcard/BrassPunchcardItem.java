package com.exotria.createbrasswire.content.punchcard;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.punchcard.PunchcardLogic;
import com.exotria.createbrasswire.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Universal immutable physical read-only memory card storing typed {@code WireValue} bundles
 * ({@code Number}, {@code String}, {@code Vec3}, {@code ItemFilter}).
 *
 * <p>Standard Brass Punchcards hold up to 8 slots; Tier 3 High-Density Punchcards hold up to 32
 * slots and support stepped Macro sequences inside a {@link BrassCardDeckBlock}.
 */
public class BrassPunchcardItem extends Item {

    private final int maxSlots;
    private final boolean macroCapable;

    public BrassPunchcardItem(Properties properties, int maxSlots, boolean macroCapable) {
        super(properties);
        this.maxSlots = Math.max(1, Math.min(PunchcardData.HIGH_DENSITY_MAX_SLOTS, maxSlots));
        this.macroCapable = macroCapable;
    }

    public int getMaxSlots() {
        return maxSlots;
    }

    public boolean isMacroCapable() {
        return macroCapable;
    }

    public static int getMaxSlots(ItemStack stack) {
        return stack.getItem() instanceof BrassPunchcardItem item ? item.getMaxSlots() : PunchcardData.STANDARD_MAX_SLOTS;
    }

    public static boolean isMacroCapable(ItemStack stack) {
        return stack.getItem() instanceof BrassPunchcardItem item && item.isMacroCapable();
    }

    public static PunchcardData getCardData(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return PunchcardData.BLANK;
        }
        PunchcardData data = stack.get(ModDataComponents.PUNCHCARD_DATA.get());
        return data == null ? PunchcardData.BLANK : data;
    }

    public static void setCardData(ItemStack stack, PunchcardData data) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        if (data == null || (data.isBlank() && data.stripeColorRgb() == PunchcardData.DEFAULT_STRIPE_RGB && data.cardName().isEmpty())) {
            stack.remove(ModDataComponents.PUNCHCARD_DATA.get());
        } else {
            stack.set(ModDataComponents.PUNCHCARD_DATA.get(), data);
        }
    }

    public static int getStripeColorRgb(ItemStack stack) {
        return getCardData(stack).stripeColorRgb();
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        PunchcardData data = getCardData(stack);
        return (macroCapable && data.isStampedRom()) || super.isFoil(stack);
    }

    @Override
    public Component getName(ItemStack stack) {
        PunchcardData data = getCardData(stack);
        if (!data.cardName().isEmpty()) {
            return Component.literal(data.cardName()).withStyle(
                    data.isCorrupted() ? ChatFormatting.RED : (data.isMacro() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GOLD)
            );
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        PunchcardData data = getCardData(stack);
        switch (data.kind()) {
            case BLANK -> tooltipComponents.add(Component.literal("[Blank — " + maxSlots + " slots ready]")
                    .withStyle(ChatFormatting.GRAY));
            case PUNCHED -> {
                tooltipComponents.add(Component.literal("[Punched: " + data.slotCount() + " / " + maxSlots + " slots]")
                        .withStyle(ChatFormatting.AQUA));
                tooltipComponents.add(Component.literal(PunchcardLogic.formatHolePatternAscii(data.holePatternHash()))
                        .withStyle(ChatFormatting.GOLD));
                appendSlotPreview(tooltipComponents, data, 4);
            }
            case MACRO -> {
                tooltipComponents.add(Component.literal("[Macro: " + data.stepCount() + " steps × " + data.stepWidth() + " ch]")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                tooltipComponents.add(Component.literal(PunchcardLogic.formatHolePatternAscii(data.holePatternHash()))
                        .withStyle(ChatFormatting.GOLD));
                appendSlotPreview(tooltipComponents, data, 4);
            }
            case CORRUPTED -> {
                tooltipComponents.add(Component.literal("[Corrupted — Decode in Brass Card Deck]")
                        .withStyle(ChatFormatting.RED));
                tooltipComponents.add(Component.literal("Mode: " + data.corruptionMode().serializedName())
                        .withStyle(ChatFormatting.DARK_RED));
            }
        }
        BrasswireItemDocs.appendItemTooltip(this, tooltipComponents);
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
    }

    private static void appendSlotPreview(List<Component> out, PunchcardData data, int maxLines) {
        int show = Math.min(data.slotCount(), maxLines);
        for (int i = 0; i < show; i++) {
            out.add(Component.literal("  #" + (i + 1) + ": " + PunchcardLogic.formatSlotCompact(data.valueAt(i)))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        if (data.slotCount() > show) {
            out.add(Component.literal("  ... +" + (data.slotCount() - show) + " more")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
