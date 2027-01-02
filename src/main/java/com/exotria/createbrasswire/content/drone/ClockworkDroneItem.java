package com.exotria.createbrasswire.content.drone;

import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.NoseAttachment;
import com.exotria.createbrasswire.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

/**
 * Priority 5C folded {@code Programmable Clockwork Drone} item ({@code clockwork_drone}).
 *
 * <p>Right-click a {@link BrassDroneDockBlock} to dock/bind it, or right-click any open block to
 * deploy it in flight. Retains charge cleanly across pickup and re-deployment.
 */
public class ClockworkDroneItem extends Item {

    public ClockworkDroneItem(Properties properties) {
        super(properties);
    }

    public static int getCharge(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return ClockworkDroneLogic.MAX_CHARGE;
        Integer c = stack.get(ModDataComponents.RESONANT_CHARGE.get());
        return c == null ? ClockworkDroneLogic.MAX_CHARGE : Math.max(0, Math.min(ClockworkDroneLogic.MAX_CHARGE, c));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getLevel() instanceof ServerLevel sl)) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = ctx.getItemInHand();
        BlockPos clicked = ctx.getClickedPos();
        if (sl.getBlockEntity(clicked) instanceof BrassDroneDockBlockEntity dock) {
            String key = stack.has(DataComponents.CUSTOM_NAME) ? stack.getHoverName().getString() : "drone_1";
            dock.dockFromItem(key, getCharge(stack), ctx.getPlayer());
            if (ctx.getPlayer() == null || !ctx.getPlayer().getAbilities().instabuild) {
                stack.shrink(1);
            }
            return InteractionResult.CONSUME;
        }
        BlockPos spawnPos = clicked.relative(ctx.getClickedFace());
        String key = stack.has(DataComponents.CUSTOM_NAME) ? stack.getHoverName().getString() : "drone_1";
        ClockworkDroneEntity.spawnFromDock(sl, spawnPos.below(), key, NoseAttachment.TOUCHSCREEN,
                "100% WIRED DRONE", getCharge(stack));
        sl.playSound(null, spawnPos, SoundEvents.PISTON_EXTEND, SoundSource.NEUTRAL, 0.6f, 1.35f);
        if (ctx.getPlayer() == null || !ctx.getPlayer().getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Charge: " + getCharge(stack) + "/" + ClockworkDroneLogic.MAX_CHARGE)
                .withStyle(ChatFormatting.GOLD));
        BrasswireItemDocs.appendItemTooltip("clockwork_drone", tooltip);
    }
}
