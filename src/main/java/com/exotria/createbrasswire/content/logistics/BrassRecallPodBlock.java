package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 5C {@code Emergency Recall / Phase-Locked Ejector Pod} ({@code brass_recall_pod}).
 *
 * <p>Right-click with empty hand to bind yourself as the opt-in rescue pilot; right-click with a
 * calibrated crystal ({@code Pristine Resonant Shard}, {@code Bottled Storm-Charge}, or
 * {@code Phase Shard}) or pipe one in via Hopper/Chute to arm the pod. Pulsing {@code Recall=1}
 * (from a {@code Player Telemetry Link} low-HP alarm or {@code Subterranean Telegraph} Dead Man's
 * Switch) yanks the bound pilot safely back into this pod across any dimension!
 */
public class BrassRecallPodBlock extends Block implements EntityBlock {

    public BrassRecallPodBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit
    ) {
        if (stack.getItem() instanceof WiringToolItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (BrassRecallPodBlockEntity.isValidCrystal(stack)
                && level.getBlockEntity(pos) instanceof BrassRecallPodBlockEntity be) {
            if (!level.isClientSide && be.insertCrystalFromPlayer(player, stack)) {
                return ItemInteractionResult.SUCCESS;
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit
    ) {
        if (level.getBlockEntity(pos) instanceof BrassRecallPodBlockEntity be) {
            if (!level.isClientSide) {
                be.bindPilot(player);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof BrassRecallPodBlockEntity be) {
            ItemStack crystals = be.drainCrystals();
            if (!crystals.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, crystals);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrassRecallPodBlockEntity(pos, state);
    }
}
