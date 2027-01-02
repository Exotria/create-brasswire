package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 5C {@code Brass Launch Mortar} ({@code brass_launch_mortar}) for Orbital / Pneumatic
 * Supply Drop Pods.
 *
 * <p>Accepts supplies via Create Funnels/Chutes/Hoppers ({@code IItemHandler}) or direct
 * right-click insertion, and launches a parachuting supply capsule onto a wired {@code TargetPos}
 * when {@code Launch} pulses high.
 */
public class BrassLaunchMortarBlock extends Block implements EntityBlock {

    public BrassLaunchMortarBlock(Properties properties) {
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
        if (!stack.isEmpty() && level.getBlockEntity(pos) instanceof BrassLaunchMortarBlockEntity be) {
            if (!level.isClientSide && be.insertItemFromPlayer(player, stack)) {
                return ItemInteractionResult.SUCCESS;
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof BrassLaunchMortarBlockEntity be) {
            for (ItemStack drop : be.drainAllItems()) {
                if (!drop.isEmpty()) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, drop);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrassLaunchMortarBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.BRASS_LAUNCH_MORTAR.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof BrassLaunchMortarBlockEntity mortar) {
                mortar.serverTick();
            }
        };
    }
}
