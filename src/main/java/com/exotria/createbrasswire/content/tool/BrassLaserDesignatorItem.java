package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.content.sensor.BrassRangerBlockEntity;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Priority 5A {@code Handheld Brass Laser Designator} ({@code brass_laser_designator}).
 *
 * <p>Click-to-Ping or Hold-to-Track (4 Hz while held): raycasts up to 96m across blocks and entities,
 * displays crisp action-bar telemetry, paints a glowing target sparkle, and broadcasts {@code HitPos (Vec3)}
 * on channel {@code 0} and {@code HitTarget (Target)} on channel {@code 1} of its Wireless Key
 * ({@code "designator"} by default, or the item's Anvil custom name!).
 */
public class BrassLaserDesignatorItem extends Item {

    public BrassLaserDesignatorItem(Properties properties) {
        super(properties);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        player.startUsingItem(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            fireDesignatorPulse(sp, stack, false);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity living, ItemStack stack, int remainingUseDuration) {
        if (level.isClientSide || !(living instanceof ServerPlayer sp)) {
            return;
        }
        int elapsed = getUseDuration(stack, living) - remainingUseDuration;
        if (elapsed > 0 && (elapsed % 5) == 0) {
            // 4 Hz Hold-to-Track
            fireDesignatorPulse(sp, stack, true);
        }
    }

    private static void fireDesignatorPulse(ServerPlayer sp, ItemStack stack, boolean tracking) {
        ServerLevel sl = sp.serverLevel();
        Vec3 eye = sp.getEyePosition();
        Vec3 look = sp.getLookAngle().normalize();
        Vec3 start = eye.add(look.scale(0.6));

        BrassRangerBlockEntity.RaycastSample hit = BrassRangerBlockEntity.performRaycast(
                sl, start, look, HandheldToolsLogic.DESIGNATOR_MAX_RANGE, true, false
        );

        Vec3d hitPos = new Vec3d(hit.hitPos().x, hit.hitPos().y, hit.hitPos().z);
        String label = hit.hitTarget().isValid() ? hit.hitTarget().label() : hit.hitBlockId();
        sp.displayClientMessage(
                Component.literal(HandheldToolsLogic.formatDesignatorActionBar(tracking, hit.distance(), hitPos, label)),
                true
        );

        if (hit.hit()) {
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, hitPos.x(), hitPos.y(), hitPos.z(), 4, 0.08, 0.08, 0.08, 0.02);
        }
        if (!tracking) {
            sl.playSound(null, sp.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.45f, 1.75f);
        }

        // Broadcast HitPos on channel 0 and HitTarget on channel 1 under custom name or "designator"
        String key = stack.has(DataComponents.CUSTOM_NAME)
                ? HandheldToolsLogic.sanitizeRadioKey(stack.getHoverName().getString())
                : "designator";
        String dim = sl.dimension().location().toString();
        Vec3d playerPos = new Vec3d(eye.x, eye.y, eye.z);
        int ownerHash = sp.getUUID().hashCode();

        publish(dim, key, 0, ownerHash, playerPos, WireValue.ofVector(hitPos));
        publish(dim, key, 1, ownerHash, playerPos, WireValue.ofTarget(hit.hitTarget()));
    }

    private static void publish(String dim, String key, int ch, int ownerHash, Vec3d pos, WireValue val) {
        NodeAddr addr = NodeAddr.of(new GridPos(ownerHash, -99980, ch), 0);
        for (Runnable cb : WirelessTransceiverRegistry.registerOrUpdate(
                dim, key, ch, addr, pos, WirelessTransceiverRegistry.MAX_RANGE, true, val, null)) {
            cb.run();
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        com.exotria.createbrasswire.content.base.BrasswireItemDocs.appendItemTooltip("brass_laser_designator", tooltip);
    }
}
