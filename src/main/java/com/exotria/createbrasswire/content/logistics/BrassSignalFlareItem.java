package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.tool.HandheldToolsLogic;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

/**
 * Priority 5C handheld {@code Brass Signal Flare} ({@code brass_signal_flare}).
 *
 * <p>Right-click to ignite a glowing brass signal plume and broadcast the flare's landing
 * {@code Vec3} onto {@code WirelessTransceiverRegistry} (Channel 0 = {@code TargetPos},
 * Channel 1 = {@code 1.0} Launch pulse) under key {@code "supply_flare"} (or the item's Anvil
 * custom name) so a base {@code Brass Launch Mortar} can fire a parachuting supply drop pod
 * straight onto your coordinates!
 */
public class BrassSignalFlareItem extends Item {

    public BrassSignalFlareItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            ServerLevel sl = sp.serverLevel();
            Vec3 pos = sp.position();
            Vec3d dropVec = new Vec3d(Math.round(pos.x * 10.0) / 10.0, Math.round(pos.y * 10.0) / 10.0, Math.round(pos.z * 10.0) / 10.0);
            String key = stack.has(DataComponents.CUSTOM_NAME)
                    ? HandheldToolsLogic.sanitizeRadioKey(stack.getHoverName().getString())
                    : "supply_flare";
            String dim = sl.dimension().location().toString();
            int ownerHash = sp.getUUID().hashCode();

            publish(dim, key, 0, ownerHash, dropVec, WireValue.ofVector(dropVec));
            publish(dim, key, 1, ownerHash, dropVec, WireValue.ofNumber(1.0));

            for (int y = 0; y < 14; y += 2) {
                sl.sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.8 + y, pos.z, 3, 0.15, 0.25, 0.15, 0.01);
                sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x, pos.y + 1.0 + y, pos.z, 2, 0.2, 0.3, 0.2, 0.02);
            }
            sl.playSound(null, sp.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.85f, 1.15f);
            sp.displayClientMessage(Component.literal(String.format(Locale.ROOT,
                    "Brass Signal Flare lit [%s] -> (%.0f, %.0f, %.0f)", key, dropVec.x(), dropVec.y(), dropVec.z())), true);
            sp.getCooldowns().addCooldown(this, 40);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static void publish(String dim, String key, int ch, int ownerHash, Vec3d pos, WireValue val) {
        NodeAddr addr = NodeAddr.of(new GridPos(ownerHash, -99970, ch), 0);
        for (Runnable cb : WirelessTransceiverRegistry.registerOrUpdate(
                dim, key, ch, addr, pos, WirelessTransceiverRegistry.MAX_RANGE, true, val, null)) {
            cb.run();
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BrasswireItemDocs.appendItemTooltip("brass_signal_flare", tooltip);
    }
}
