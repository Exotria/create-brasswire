package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.tool.HandheldToolsLogic;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.List;

/**
 * Priority 5A {@code Handheld Wireless Signal Radio} ({@code handheld_signal_radio}).
 *
 * <p>Opens a compact scale-safe remote console with {@code 4x Buttons} (channels {@code 0..3}),
 * {@code 2x Sliders} (channels {@code 4..5}), and {@code 1x Status Text Field} (channel {@code 6}),
 * broadcasting event-driven onto {@link WirelessTransceiverRegistry} under its configured {@code NetworkKey}.
 */
public class HandheldSignalRadioItem extends Item {

    public static final String TAG_KEY = "RadioKey";
    public static final String TAG_BUTTONS = "RadioButtons";
    public static final String TAG_SLIDER_A = "RadioSliderA";
    public static final String TAG_SLIDER_B = "RadioSliderB";
    public static final String TAG_STATUS = "RadioStatus";

    public HandheldSignalRadioItem(Properties properties) {
        super(properties);
    }

    public static String getNetworkKey(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return HandheldToolsLogic.sanitizeRadioKey(tag.getString(TAG_KEY));
    }

    public static int getButtonsMask(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.getInt(TAG_BUTTONS) & 0x0F;
    }

    public static float getSliderA(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return (float) HandheldToolsLogic.clampSlider(tag.getFloat(TAG_SLIDER_A));
    }

    public static float getSliderB(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return (float) HandheldToolsLogic.clampSlider(tag.getFloat(TAG_SLIDER_B));
    }

    public static String getStatusText(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return HandheldToolsLogic.sanitizeStatus(tag.getString(TAG_STATUS));
    }

    public static void applyAndBroadcast(
            ServerPlayer player,
            ItemStack stack,
            String key,
            int buttonsMask,
            float sliderA,
            float sliderB,
            String statusText
    ) {
        String safeKey = HandheldToolsLogic.sanitizeRadioKey(key);
        int safeMask = buttonsMask & 0x0F;
        float safeA = (float) HandheldToolsLogic.clampSlider(sliderA);
        float safeB = (float) HandheldToolsLogic.clampSlider(sliderB);
        String safeStatus = HandheldToolsLogic.sanitizeStatus(statusText);

        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putString(TAG_KEY, safeKey);
        tag.putInt(TAG_BUTTONS, safeMask);
        tag.putFloat(TAG_SLIDER_A, safeA);
        tag.putFloat(TAG_SLIDER_B, safeB);
        tag.putString(TAG_STATUS, safeStatus);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        String dim = player.serverLevel().dimension().location().toString();
        Vec3d pos = new Vec3d(player.getX(), player.getEyeY(), player.getZ());
        int ownerHash = player.getUUID().hashCode();

        // Publish Channels 0..3 (Buttons), 4..5 (Sliders), 6 (Status String) event-driven!
        publishChannel(dim, safeKey, 0, ownerHash, pos, WireValue.ofNumber(((safeMask & 1) != 0) ? 1.0 : 0.0));
        publishChannel(dim, safeKey, 1, ownerHash, pos, WireValue.ofNumber(((safeMask & 2) != 0) ? 1.0 : 0.0));
        publishChannel(dim, safeKey, 2, ownerHash, pos, WireValue.ofNumber(((safeMask & 4) != 0) ? 1.0 : 0.0));
        publishChannel(dim, safeKey, 3, ownerHash, pos, WireValue.ofNumber(((safeMask & 8) != 0) ? 1.0 : 0.0));
        publishChannel(dim, safeKey, 4, ownerHash, pos, WireValue.ofNumber(safeA));
        publishChannel(dim, safeKey, 5, ownerHash, pos, WireValue.ofNumber(safeB));
        publishChannel(dim, safeKey, 6, ownerHash, pos, WireValue.ofString(safeStatus));

        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                SoundSource.PLAYERS, 0.35f, 1.35f);
    }

    private static void publishChannel(
            String dim, String key, int channel, int ownerHash, Vec3d pos, WireValue val
    ) {
        NodeAddr addr = NodeAddr.of(new GridPos(ownerHash, -99990, channel), 0);
        List<Runnable> callbacks = WirelessTransceiverRegistry.registerOrUpdate(
                dim, key, channel, addr, pos, WirelessTransceiverRegistry.MAX_RANGE, true, val, null);
        for (Runnable cb : callbacks) {
            cb.run();
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.ClientScreenOpener.openHandheldRadio(hand == InteractionHand.OFF_HAND, stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        com.exotria.createbrasswire.content.base.BrasswireItemDocs.appendItemTooltip("handheld_signal_radio", tooltip);
    }
}
