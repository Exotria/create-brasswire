package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Tier 3 Brass Toolgun upgrade module unlocking:
 * <ul>
 *     <li><b>X-Ray Concealed-Wire Trace:</b> Renders hidden wires through solid walls while held.</li>
 *     <li><b>Pocket Oscilloscope &amp; Spectrum Sniffer:</b> Live waveform + signal compass on the Toolgun screen.</li>
 *     <li><b>Extended Wiring Range (2x):</b> Doubles max Toolgun interaction &amp; wire span reach.</li>
 * </ul>
 *
 * <p>Install by right-clicking onto a Brass Toolgun in inventory or clicking <i>Install Lens</i>
 * inside the Toolgun Settings screen.
 */
public class PrecisionLensItem extends Item {

    public PrecisionLensItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        tooltipComponents.add(Component.translatable("tooltip.create_brasswire.precision_lens.tier")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        BrasswireItemDocs.appendItemTooltip("precision_lens", tooltipComponents);
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
    }
}
