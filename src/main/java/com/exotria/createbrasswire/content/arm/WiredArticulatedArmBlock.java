package com.exotria.createbrasswire.content.arm;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 3 {@code Wired Articulated Arm} ({@code wired_articulated_arm}).
 *
 * <p>Coordinate-driven {@code Vec3} manipulator with smooth client-side 2-segment IK, zero idle
 * tick cost, Item Mode, Claim-Safe Atomic Block Mode, and optional Tier 3 High-Speed upgrade
 * (right-click with a {@code Calibrated Resonant Lens}).
 */
public class WiredArticulatedArmBlock extends Block implements EntityBlock {

    public static final BooleanProperty HOLDING = BooleanProperty.create("holding");

    public WiredArticulatedArmBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(HOLDING, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HOLDING);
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
        if (stack.is(ModItems.CALIBRATED_RESONANT_LENS.get())
                && level.getBlockEntity(pos) instanceof WiredArticulatedArmBlockEntity be) {
            if (!level.isClientSide && be.installHighSpeedUpgrade(player, stack)) {
                return ItemInteractionResult.SUCCESS;
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof WiredArticulatedArmBlockEntity be) {
            be.dropHeldContents();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WiredArticulatedArmBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.WIRED_ARTICULATED_ARM.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof WiredArticulatedArmBlockEntity arm) {
                arm.serverTick();
            }
        };
    }
}
