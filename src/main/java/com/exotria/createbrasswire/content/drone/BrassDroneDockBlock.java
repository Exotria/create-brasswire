package com.exotria.createbrasswire.content.drone;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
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
 * Priority 5C {@code Brass Drone Dock} ({@code brass_drone_dock}) — {@code 1×1} home landing pad,
 * fast charger, wireless chassis-bus uplink, and 1-click fail-safe Recall / Respawn pad for
 * {@link ClockworkDroneEntity}.
 */
public class BrassDroneDockBlock extends Block implements EntityBlock {

    public BrassDroneDockBlock(Properties properties) {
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
        if (stack.getItem() instanceof WiringToolItem || stack.getItem() instanceof ClockworkDroneItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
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
        if (level.getBlockEntity(pos) instanceof BrassDroneDockBlockEntity dock) {
            if (!level.isClientSide) {
                dock.handlePlayerClick(player);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrassDroneDockBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.BRASS_DRONE_DOCK.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof BrassDroneDockBlockEntity dock) {
                dock.serverTick();
            }
        };
    }
}
