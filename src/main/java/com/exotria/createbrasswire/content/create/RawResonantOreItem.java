package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.kinetic.ResonantResourceLogic;
import com.exotria.createbrasswire.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Locale;

/**
 * Raw Resonant Ore chunk carrying a per-item {@code ORE_FREQUENCY} (8..56 Hz).
 * Milling or crushing at {@code Clamp(OreFreq * 2 + 16, 32, 128)} RPM yields 3× Resonant Dust
 * and a 25% chance at an intact Resonant Crystal Cluster.
 */
public class RawResonantOreItem extends Item {

    public RawResonantOreItem(Properties properties) {
        super(properties);
    }

    public static float getFrequency(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0.0f;
        }
        Float raw = stack.get(ModDataComponents.ORE_FREQUENCY.get());
        return raw == null ? 0.0f : (float) ResonantResourceLogic.sanitizeOreFreq(raw);
    }

    public static void setFrequency(ItemStack stack, float freqHz) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        float clean = (float) ResonantResourceLogic.sanitizeOreFreq(freqHz);
        if (clean <= 0.0f) {
            stack.remove(ModDataComponents.ORE_FREQUENCY.get());
        } else {
            stack.set(ModDataComponents.ORE_FREQUENCY.get(), clean);
        }
    }

    public static float ensureFrequency(ItemStack stack, RandomSource random) {
        float existing = getFrequency(stack);
        if (existing > 0.0f) {
            return existing;
        }
        double roll = random != null ? random.nextDouble() : Math.random();
        float rolled = ResonantResourceLogic.quantizeRolledFreq(roll);
        setFrequency(stack, rolled);
        return rolled;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        super.inventoryTick(stack, level, entity, slotId, isSelected);
        if (!level.isClientSide && getFrequency(stack) <= 0.0f) {
            ensureFrequency(stack, level.random);
        }
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        float freq = getFrequency(stack);
        if (freq > 0.0f) {
            double targetRpm = ResonantResourceLogic.computeTargetMillRpm(freq);
            tooltipComponents.add(Component.translatable(
                    "tooltip.create_brasswire.raw_resonant_ore.freq",
                    String.format(Locale.ROOT, "%.0f", freq),
                    String.format(Locale.ROOT, "%.0f", targetRpm)
            ).withStyle(ChatFormatting.AQUA));
        } else {
            tooltipComponents.add(Component.translatable("tooltip.create_brasswire.raw_resonant_ore.unmeasured")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        BrasswireItemDocs.appendItemTooltip(this, tooltipComponents);
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
    }
}
