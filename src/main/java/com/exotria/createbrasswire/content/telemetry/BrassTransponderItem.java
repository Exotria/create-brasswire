package com.exotria.createbrasswire.content.telemetry;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Priority 5A opt-in {@code Brass Transponder} ({@code brass_transponder}).
 *
 * <p>Acts as a player-controlled privacy kill-switch for {@code Personal Transceiver} telemetry:
 * vitals, location, and watchdogs only stream while carried and active. Right-click in hand to
 * toggle Active/Muted; right-click a {@code Personal Transceiver} block to bind your UUID.
 */
public class BrassTransponderItem extends Item {

    private static final String TAG_MUTED = "TransponderMuted";

    public BrassTransponderItem(Properties properties) {
        super(properties);
    }

    public static boolean isMuted(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        return cd != null && cd.copyTag().getBoolean(TAG_MUTED);
    }

    public static void setMuted(ItemStack stack, boolean muted) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (muted) {
            tag.putBoolean(TAG_MUTED, true);
        } else {
            tag.remove(TAG_MUTED);
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    /** Returns true if the player carries at least one unmuted Brass Transponder in inventory or offhand. */
    public static boolean hasActiveTransponder(Player player) {
        if (player == null) {
            return false;
        }
        if (isActiveTransponderStack(player.getOffhandItem())) {
            return true;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (isActiveTransponderStack(player.getInventory().getItem(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isActiveTransponderStack(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BrassTransponderItem && !isMuted(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return !isMuted(stack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            boolean nextMuted = !isMuted(stack);
            setMuted(stack, nextMuted);
            level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.45f, nextMuted ? 0.75f : 1.35f);
            player.displayClientMessage(Component.translatable(
                    nextMuted ? "message.create_brasswire.transponder_muted"
                            : "message.create_brasswire.transponder_active"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        boolean muted = isMuted(stack);
        tooltip.add(Component.literal(muted ? "Status: MUTED (Telemetry Off)" : "Status: ACTIVE (Telemetry Ready)")
                .withStyle(muted ? ChatFormatting.RED : ChatFormatting.AQUA));
        BrasswireItemDocs.appendItemTooltip("brass_transponder", tooltip);
    }
}
