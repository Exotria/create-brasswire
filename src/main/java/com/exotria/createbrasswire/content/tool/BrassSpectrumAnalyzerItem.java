package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.tool.HandheldToolsLogic;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Priority 5A Tier 2 {@code Handheld Brass Spectrum Analyzer} ({@code brass_spectrum_analyzer}).
 *
 * <p>Throttled {@code 2 Hz} (every 10 ticks while held in mainhand or offhand, {@code 0} cost in backpack)
 * active-channel sniffer &amp; directional finder showing bearing arrow, distance, network key,
 * channel index, and signal strength bar on the action bar.
 */
public class BrassSpectrumAnalyzerItem extends Item {

    public BrassSpectrumAnalyzerItem(Properties properties) {
        super(properties);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        if (level.isClientSide || !(entity instanceof ServerPlayer sp)) {
            return;
        }
        boolean held = isSelected || sp.getOffhandItem() == stack;
        if (!held || (level.getGameTime() % 10L) != 0L) {
            return;
        }
        sniffAndDisplay(sp, false);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            sniffAndDisplay(sp, true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static void sniffAndDisplay(ServerPlayer sp, boolean showEmptyNotice) {
        String dim = sp.serverLevel().dimension().location().toString();
        Vec3d playerPos = new Vec3d(sp.getX(), sp.getEyeY(), sp.getZ());
        List<WirelessTransceiverRegistry.SniffedSignal> signals =
                WirelessTransceiverRegistry.sniffActiveTransmitters(dim, playerPos, HandheldToolsLogic.SPECTRUM_SNIFF_RADIUS);

        if (signals.isEmpty()) {
            if (showEmptyNotice) {
                sp.displayClientMessage(Component.translatable("message.create_brasswire.spectrum_none"), true);
            }
            return;
        }
        WirelessTransceiverRegistry.SniffedSignal best = signals.getFirst();
        double bearing = HandheldToolsLogic.computeRelativeBearingDeg(playerPos, sp.getYRot(), best.worldPos());
        String arrow = HandheldToolsLogic.bearingToArrow(bearing);
        sp.displayClientMessage(
                Component.literal(HandheldToolsLogic.formatSpectrumActionBar(
                        arrow, best.distance(), best.networkKey(), best.channel(), best.signalStrength(), signals.size())),
                true
        );
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        com.exotria.createbrasswire.content.base.BrasswireItemDocs.appendItemTooltip("brass_spectrum_analyzer", tooltip);
    }
}
