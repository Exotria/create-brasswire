package com.exotria.createbrasswire.content.hud;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.hud.WireHudLogic;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Priority 5A wearable {@code Aviator Monocle} ({@code aviator_monocle}) driving the client-side
 * {@code Wired HUD} overlay.
 *
 * <p>Wearable in the Head slot (or held in offhand). Right-click equips; Shift+Right-Click cycles
 * the HUD corner ({@code Top-Right -> Top-Left -> Bottom-Right -> Hidden}). Right-click a
 * {@code HUD Transmitter} block to pair its channel key.
 */
public class AviatorMonocleItem extends Item implements Equipable {

    private static final String TAG_KEY = "HudKey";
    private static final String TAG_CORNER = "HudCorner";

    public AviatorMonocleItem(Properties properties) {
        super(properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    public static String getHudKey(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd != null && cd.copyTag().contains(TAG_KEY)) {
            String k = WirelessTransceiverRegistry.sanitizeKey(cd.copyTag().getString(TAG_KEY));
            if (!k.isEmpty()) {
                return k;
            }
        }
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            String k = WirelessTransceiverRegistry.sanitizeKey(stack.getHoverName().getString());
            if (!k.isEmpty()) {
                return k;
            }
        }
        return "hud";
    }

    public static void setHudKey(ItemStack stack, String key) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        String safe = WirelessTransceiverRegistry.sanitizeKey(key);
        if (safe.isEmpty()) {
            tag.remove(TAG_KEY);
        } else {
            tag.putString(TAG_KEY, safe);
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    public static int getCornerMode(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) {
            return WireHudLogic.CORNER_TOP_RIGHT;
        }
        return Math.floorMod(cd.copyTag().getInt(TAG_CORNER), WireHudLogic.CORNER_COUNT);
    }

    public static int cycleCornerMode(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        int next = (Math.floorMod(tag.getInt(TAG_CORNER), WireHudLogic.CORNER_COUNT) + 1) % WireHudLogic.CORNER_COUNT;
        tag.putInt(TAG_CORNER, next);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return next;
    }

    /** Returns the active worn (head slot) or offhand monocle stack, or EMPTY if none. */
    public static ItemStack findActiveMonocle(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!head.isEmpty() && head.getItem() instanceof AviatorMonocleItem) {
            return head;
        }
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty() && offhand.getItem() instanceof AviatorMonocleItem) {
            return offhand;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                int next = cycleCornerMode(stack);
                String cornerName = switch (next) {
                    case WireHudLogic.CORNER_TOP_LEFT -> "Top-Left";
                    case WireHudLogic.CORNER_BOTTOM_RIGHT -> "Bottom-Right";
                    case WireHudLogic.CORNER_HIDDEN -> "Hidden";
                    default -> "Top-Right";
                };
                level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.45f, 1.2f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.monocle_corner", cornerName), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return swapWithEquipmentSlot(this, level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.literal("HUD Key: \"" + getHudKey(stack) + "\"").withStyle(ChatFormatting.AQUA));
        BrasswireItemDocs.appendItemTooltip("aviator_monocle", tooltip);
    }
}
