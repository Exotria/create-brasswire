package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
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
 * Priority 5B dual-axis {@code Resonant Dish} ({@code resonant_dish}) structure radar.
 *
 * <p>Sweeps {@code Azimuth} + {@code Elevation} for buried Makers Caches, Harmonic Vaults,
 * Open-Band Pirate Radio broadcasts, and eerie Ghost Pings. Right-click with a blank
 * {@code Brass Punchcard} while locked to stamp the bearing; right-click with a
 * {@code Calibrated Resonant Lens} to boost range and signal clarity.
 */
public class ResonantDishBlock extends Block implements EntityBlock {

    public static final BooleanProperty LOCKED = BooleanProperty.create("locked");

    public ResonantDishBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LOCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LOCKED);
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
        if (level.getBlockEntity(pos) instanceof ResonantDishBlockEntity be) {
            if (stack.is(ModItems.CALIBRATED_RESONANT_LENS.get())) {
                if (!level.isClientSide && be.installLens(player, stack)) {
                    return ItemInteractionResult.SUCCESS;
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (stack.getItem() instanceof BrassPunchcardItem) {
                if (!level.isClientSide) {
                    be.stampBearingCard(player, stack);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ResonantDishBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.RESONANT_DISH.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof ResonantDishBlockEntity dish) {
                dish.serverTick();
            }
        };
    }
}
